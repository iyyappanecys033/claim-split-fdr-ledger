package com.fdrledger.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ProdSecurityValidatorTest {

    @Configuration
    @EnableConfigurationProperties(AppProperties.class)
    static class TestProdConfig {}

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestProdConfig.class, ProdSecurityValidator.class);

    @Test
    void prodProfileRejectsWeakOrDefaultHmacSecretOnStartup() {
        contextRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "fdr.attestation.hmac-secret=dev-attestation-hmac-secret-change-in-prod"
                )
                .run(context -> assertThat(context).hasFailed());

        contextRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "fdr.attestation.hmac-secret=short-secret"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void prodProfileAcceptsStrongRandomHmacSecret() {
        contextRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "fdr.attestation.hmac-secret=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ProdSecurityValidator.class);
                });
    }
}
