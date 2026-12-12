package com.fdrledger.security;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * Argon2id password hashing and password complexity/compromised-list policy enforcement.
 */
@Service
public class PasswordPolicyService {

    private static final int MIN_LENGTH = 12;
    private static final int MAX_LENGTH = 128;
    private static final Set<String> COMMON_WEAK_PASSWORDS = Set.of(
            "password123!", "admin123456!", "qwerty123456!", "changeme123!",
            "welcome12345!", "fdrledger123!", "letmein12345!"
    );

    private final Argon2PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    public PasswordEncoder passwordEncoder() {
        return encoder;
    }

    public String encodeAndValidate(String rawPassword) {
        validate(rawPassword);
        return encoder.encode(rawPassword);
    }

    public boolean matches(String rawPassword, String encodedHash) {
        if (rawPassword == null || encodedHash == null || encodedHash.isBlank()) {
            return false;
        }
        return encoder.matches(rawPassword, encodedHash);
    }

    public void validate(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < MIN_LENGTH || rawPassword.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "Password must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters"
            );
        }
        if (COMMON_WEAK_PASSWORDS.contains(rawPassword.toLowerCase())) {
            throw new IllegalArgumentException("Password is too common; choose a stronger passphrase");
        }
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;
        for (char c : rawPassword.toCharArray()) {
            if (Character.isUpperCase(c)) hasUpper = true;
            else if (Character.isLowerCase(c)) hasLower = true;
            else if (Character.isDigit(c)) hasDigit = true;
            else hasSpecial = true;
        }
        if (!hasUpper || !hasLower || !hasDigit || !hasSpecial) {
            throw new IllegalArgumentException(
                    "Password must include uppercase, lowercase, digit, and special characters"
            );
        }
    }
}
