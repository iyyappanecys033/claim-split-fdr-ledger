package com.fdrledger.security;

import com.fdrledger.config.AppProperties;
import com.fdrledger.domain.service.CanonicalJsonService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Phase3SecurityUnitTest {

    @Test
    void argon2idPasswordPolicyEncodesVerifiesAndRejectsWeakPasswords() {
        PasswordPolicyService service = new PasswordPolicyService();
        String hash = service.encodeAndValidate("StrongPass!2026");

        assertThat(hash).startsWith("$argon2id$");
        assertThat(service.matches("StrongPass!2026", hash)).isTrue();
        assertThat(service.matches("WrongPass!2026", hash)).isFalse();

        assertThatThrownBy(() -> service.encodeAndValidate("short1!A"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.encodeAndValidate("password123!"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aesGcmEncryptsWithKeyVersionAndDetectsTampering() {
        AppProperties props = new AppProperties(
                new AppProperties.AuthProperties(false, 28800, 5, 15,
                        "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=", "v1", false),
                null, null, null, null, null
        );
        AesGcmCryptoService crypto = new AesGcmCryptoService(props);
        String enc = crypto.encrypt("JBSWY3DPEHPK3PXP");

        assertThat(enc).startsWith("v1:");
        assertThat(crypto.decrypt(enc)).isEqualTo("JBSWY3DPEHPK3PXP");

        String tampered = enc.substring(0, enc.length() - 2) + "AA";
        assertThatThrownBy(() -> crypto.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void totpVerifiesValidCodeAndPreventsReplayInSameStep() {
        TotpService totp = new TotpService(new CanonicalJsonService());
        String secret = totp.generateBase32Secret();
        Instant fixedNow = Instant.ofEpochSecond(1_700_000_000L);
        long step = fixedNow.getEpochSecond() / 30;
        String code = totp.generateCodeForStep(secret, step);

        assertThat(totp.verifyCode(42L, secret, code, fixedNow)).isTrue();
        // Replaying same OTP in same step must fail
        assertThat(totp.verifyCode(42L, secret, code, fixedNow)).isFalse();
        assertThat(totp.verifyCode(42L, secret, "000000", fixedNow)).isFalse();

        List<String> recovery = totp.generateRecoveryCodes(8);
        assertThat(recovery).hasSize(8);
        assertThat(totp.hashRecoveryCode(recovery.getFirst())).hasSize(64);
    }

    @Test
    void tokenHashProduces64CharSha256Hex() {
        TokenHashService tokens = new TokenHashService(new CanonicalJsonService());
        String raw = tokens.generateRandomToken();
        String hash = tokens.hashToken(raw);
        assertThat(raw).hasSizeGreaterThanOrEqualTo(40);
        assertThat(hash).hasSize(64).isNotEqualTo(raw);
    }
}
