package com.fdrledger.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Fails startup in the prod profile if ATTESTATION_HMAC_SECRET is missing, short, or a known dev/demo literal.
 */
@Component
@Profile("prod")
public class ProdSecurityValidator {

    private static final int MIN_SECRET_BYTES = 32;
    private static final Set<String> FORBIDDEN_SECRETS = Set.of(
            "dev-attestation-hmac-secret-change-in-prod",
            "test-attestation-hmac-secret",
            "changeme",
            "secret",
            "dev-secret",
            "default"
    );

    private final AppProperties properties;

    public ProdSecurityValidator(AppProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void validate() {
        String secret = properties.attestation() != null ? properties.attestation().hmacSecret() : null;
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("ATTESTATION_HMAC_SECRET must be set in prod profile");
        }
        String trimmed = secret.strip();
        if (trimmed.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "ATTESTATION_HMAC_SECRET must be at least " + MIN_SECRET_BYTES + " bytes in prod profile"
            );
        }
        if (FORBIDDEN_SECRETS.contains(trimmed.toLowerCase())) {
            throw new IllegalStateException("ATTESTATION_HMAC_SECRET cannot use a dev/demo default in prod profile");
        }
        String mfaKey = properties.auth() != null ? properties.auth().mfaEncryptionKeyB64() : null;
        if (mfaKey == null || mfaKey.isBlank()) {
            throw new IllegalStateException("MFA_ENCRYPTION_KEY_B64 must be set in prod profile");
        }
        byte[] decoded = java.util.Base64.getDecoder().decode(mfaKey.strip());
        if (decoded.length != 32) {
            throw new IllegalStateException("MFA_ENCRYPTION_KEY_B64 must decode to 32 bytes (AES-256-GCM)");
        }
    }
}
