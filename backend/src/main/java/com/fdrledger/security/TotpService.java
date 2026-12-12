package com.fdrledger.security;

import com.fdrledger.domain.service.CanonicalJsonService;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RFC 6238 TOTP (HmacSHA1, 6 digits, 30s step) with replay protection and recovery code hashing.
 */
@Service
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int PERIOD_SECONDS = 30;
    private static final int DIGITS = 6;
    private static final int ALLOWED_DRIFT_STEPS = 1;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final CanonicalJsonService canonicalJsonService;
    private final ConcurrentHashMap<Long, Long> lastAcceptedStepByUser = new ConcurrentHashMap<>();

    public TotpService(CanonicalJsonService canonicalJsonService) {
        this.canonicalJsonService = canonicalJsonService;
    }

    public String generateBase32Secret() {
        byte[] raw = new byte[20];
        SECURE_RANDOM.nextBytes(raw);
        return encodeBase32(raw);
    }

    public String buildProvisioningUri(String email, String base32Secret) {
        return "otpauth://totp/FDRLedger:" + email + "?secret=" + base32Secret + "&issuer=FDRLedger&digits=6&period=30";
    }

    public boolean verifyCode(Long userId, String base32Secret, String code, Instant now) {
        if (code == null || !code.strip().matches("\\d{6}")) {
            return false;
        }
        String trimmed = code.strip();
        long currentStep = now.getEpochSecond() / PERIOD_SECONDS;
        Long lastUsed = lastAcceptedStepByUser.get(userId);

        for (long offset = -ALLOWED_DRIFT_STEPS; offset <= ALLOWED_DRIFT_STEPS; offset++) {
            long candidateStep = currentStep + offset;
            if (lastUsed != null && candidateStep <= lastUsed) {
                continue;
            }
            String expected = generateCodeForStep(base32Secret, candidateStep);
            if (MessageDigest.isEqual(expected.getBytes(), trimmed.getBytes())) {
                Long prev = lastAcceptedStepByUser.put(userId, candidateStep);
                return prev == null || candidateStep > prev;
            }
        }
        return false;
    }

    public String generateCodeForStep(String base32Secret, long step) {
        try {
            byte[] key = decodeBase32(base32Secret);
            byte[] data = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);

            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format("%0" + DIGITS + "d", otp);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP generation failed", e);
        }
    }

    public List<String> generateRecoveryCodes(int count) {
        List<String> codes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            byte[] bytes = new byte[6];
            SECURE_RANDOM.nextBytes(bytes);
            String hex = java.util.HexFormat.of().formatHex(bytes).toUpperCase();
            codes.add(hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12));
        }
        return codes;
    }

    public String hashRecoveryCode(String rawCode) {
        return canonicalJsonService.sha256Hex(rawCode.strip().toUpperCase());
    }

    private static String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return sb.toString();
    }

    private static byte[] decodeBase32(String base32) {
        String clean = base32.strip().replace("=", "").toUpperCase();
        byte[] out = new byte[(clean.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int idx = 0;
        for (char c : clean.toCharArray()) {
            int val = BASE32_ALPHABET.indexOf(c);
            if (val < 0) {
                throw new IllegalArgumentException("Invalid Base32 character");
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[idx++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return out;
    }
}
