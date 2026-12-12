package com.fdrledger.security;

import com.fdrledger.domain.service.CanonicalJsonService;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * CSPRNG token generation and SHA-256 token hashing (never stores plaintext tokens).
 */
@Service
public class TokenHashService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final CanonicalJsonService canonicalJsonService;

    public TokenHashService(CanonicalJsonService canonicalJsonService) {
        this.canonicalJsonService = canonicalJsonService;
    }

    public String generateRandomToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hashToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Token must not be blank");
        }
        return canonicalJsonService.sha256Hex(rawToken.strip());
    }
}
