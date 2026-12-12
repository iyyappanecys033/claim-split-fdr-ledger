package com.fdrledger.security;

import com.fdrledger.config.AppProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM authenticated encryption for TOTP secrets with key-version prefixing.
 */
@Service
public class AesGcmCryptoService {

    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretKey key;
    private final String keyVersion;

    public AesGcmCryptoService(AppProperties properties) {
        String keyB64 = properties.auth() != null ? properties.auth().mfaEncryptionKeyB64() : null;
        if (keyB64 == null || keyB64.isBlank()) {
            throw new IllegalStateException("fdr.auth.mfa-encryption-key-b64 must be configured");
        }
        byte[] rawKey = Base64.getDecoder().decode(keyB64.strip());
        if (rawKey.length != 32) {
            throw new IllegalStateException("MFA AES-GCM key must be 32 bytes");
        }
        this.key = new SecretKeySpec(rawKey, "AES");
        this.keyVersion = (properties.auth().mfaEncryptionKeyVersion() != null
                && !properties.auth().mfaEncryptionKeyVersion().isBlank())
                ? properties.auth().mfaEncryptionKeyVersion().strip()
                : "v1";
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return keyVersion + ":" + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM encryption failed", e);
        }
    }

    public String decrypt(String versionedPayload) {
        try {
            String[] parts = versionedPayload.split(":", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Invalid encrypted payload format");
            }
            byte[] combined = Base64.getDecoder().decode(parts[1]);
            if (combined.length <= IV_LENGTH_BYTES) {
                throw new IllegalArgumentException("Encrypted payload too short");
            }
            byte[] iv = new byte[IV_LENGTH_BYTES];
            byte[] ciphertext = new byte[combined.length - IV_LENGTH_BYTES];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH_BYTES);
            System.arraycopy(combined, IV_LENGTH_BYTES, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM decryption failed", e);
        }
    }
}
