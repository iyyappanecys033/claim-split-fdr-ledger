package com.fdrledger.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fdrledger.persistence.entity.InstitutionEntity;
import com.fdrledger.persistence.entity.MfaCredentialEntity;
import com.fdrledger.persistence.repository.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:fdr_p3_auth;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "fdr.auth.demo-enabled=false",
        "fdr.auth.bootstrap-enabled=true",
        "fdr.auth.max-failed-login-attempts=3",
        "fdr.auth.lockout-minutes=15"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class Phase3AuthIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired BootstrapService bootstrapService;
    @Autowired AuthService authService;
    @Autowired TotpService totpService;
    @Autowired UserRepository userRepo;
    @Autowired MfaCredentialRepository mfaRepo;
    @Autowired InstitutionRepository institutionRepo;
    @Autowired SecurityEventRepository securityEventRepo;
    @Autowired AuthenticationEventRepository authEventRepo;

    @Test
    void concurrentBootstrapAllowsExactlyOneInitialSuperAdmin() throws Exception {
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    bootstrapService.initializeSuperAdmin("admin" + idx + "@fdr.org", "Admin " + idx);
                    return true;
                } catch (Exception ex) {
                    System.err.println("Bootstrap thread " + idx + " failed: " + ex.getClass().getName() + " -> " + ex.getMessage());
                    return false;
                }
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int successes = 0;
        for (Future<Boolean> f : results) {
            if (f.get(10, TimeUnit.SECONDS)) successes++;
        }
        pool.shutdown();

        assertThat(successes).isEqualTo(1);
        assertThat(userRepo.count()).isEqualTo(1);
    }

    @Test
    void bootstrapPreMfaRestrictionsMfaActivationSessionRotationCsrfAndRevocation() throws Exception {
        // 1. Bootstrap init + activate
        var boot = bootstrapService.initializeSuperAdmin("root@fdr.org", "Root Admin");
        mockMvc.perform(post("/api/auth/bootstrap/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", boot.oneTimeActivationToken(),
                                "password", "RootStrongPass!2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PASSWORD_SET_MFA_PENDING"));

        // Reusing activation token must fail
        mockMvc.perform(post("/api/auth/bootstrap/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", boot.oneTimeActivationToken(),
                                "password", "RootStrongPass!2026"
                        ))))
                .andExpect(status().isBadRequest());

        // 2. Unauthenticated /api/fdrs must fail (401)
        mockMvc.perform(get("/api/fdrs")).andExpect(status().isUnauthorized());

        // 3. Login enters PRE_MFA_SETUP session + rotates session ID (via Spring Session FDR_SESSION cookie)
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "root@fdr.org",
                                "password", "RootStrongPass!2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preMfaSetupOnly").value(true))
                .andReturn();

        Cookie preSessionCookie = loginRes.getResponse().getCookie("FDR_SESSION");
        assertThat(preSessionCookie).isNotNull();

        // PRE_MFA_SETUP cannot access business endpoints (403)
        mockMvc.perform(get("/api/fdrs").cookie(preSessionCookie))
                .andExpect(status().isForbidden());

        // 4. CSRF is enforced on /api/auth/mfa/enroll (403 without CSRF)
        mockMvc.perform(post("/api/auth/mfa/enroll").cookie(preSessionCookie))
                .andExpect(status().isForbidden());

        MvcResult enrollRes = mockMvc.perform(post("/api/auth/mfa/enroll")
                        .cookie(preSessionCookie)
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode enrollJson = objectMapper.readTree(enrollRes.getResponse().getContentAsString());
        String base32Secret = enrollJson.get("base32Secret").asText();
        String recoveryCode = enrollJson.get("recoveryCodes").get(0).asText();

        // TOTP secret stored encrypted (not plaintext)
        MfaCredentialEntity storedCred = mfaRepo.findByUserId(boot.userId()).orElseThrow();
        assertThat(storedCred.getSecretCiphertext()).startsWith("v1:").doesNotContain(base32Secret);

        // 5. Verify MFA -> transitions to ACTIVE, rotates session cookie, and grants ROLE_ACTIVE_USER
        long currentStep = Instant.now().getEpochSecond() / 30;
        String validCode = totpService.generateCodeForStep(base32Secret, currentStep);
        MvcResult verifyRes = mockMvc.perform(post("/api/auth/mfa/verify")
                        .cookie(preSessionCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("totpCode", validCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preMfaSetupOnly").value(false))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        Cookie activeSessionCookie = verifyRes.getResponse().getCookie("FDR_SESSION");
        assertThat(activeSessionCookie).isNotNull();
        assertThat(activeSessionCookie.getValue()).isNotEqualTo(preSessionCookie.getValue());

        // SUPER_ADMIN is authenticated (/api/auth/me -> 200) but lacks FDR_READ (Phase 4 RBAC -> 403)
        mockMvc.perform(get("/api/auth/me").cookie(activeSessionCookie)).andExpect(status().isOk());
        mockMvc.perform(get("/api/fdrs").cookie(activeSessionCookie)).andExpect(status().isForbidden());

        // 6. Logout invalidates session
        mockMvc.perform(post("/api/auth/logout").cookie(activeSessionCookie).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/me").cookie(activeSessionCookie))
                .andExpect(status().isUnauthorized());

        // 7. Replaying same TOTP step fails (401); recovery code works once then fails
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "root@fdr.org",
                                "password", "RootStrongPass!2026",
                                "mfaCode", validCode
                        ))))
                .andExpect(status().isUnauthorized());

        MvcResult recLogin = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "root@fdr.org",
                                "password", "RootStrongPass!2026",
                                "recoveryCode", recoveryCode
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        Cookie recSessionCookie = recLogin.getResponse().getCookie("FDR_SESSION");
        assertThat(recSessionCookie).isNotNull();

        // Reusing same recovery code must fail
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "root@fdr.org",
                                "password", "RootStrongPass!2026",
                                "recoveryCode", recoveryCode
                        ))))
                .andExpect(status().isUnauthorized());

        // 8. Account disablement by SUPER_ADMIN revokes target user's active sessions
        String invToken = objectMapper.readTree(
                mockMvc.perform(post("/api/auth/invitations")
                                .cookie(recSessionCookie)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "email", "target-disable@fdr.org",
                                        "roleName", "AUDITOR"
                                ))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("invitationToken").asText();

        Long targetUserId = objectMapper.readTree(
                mockMvc.perform(post("/api/auth/invitations/accept")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "token", invToken,
                                        "fullName", "Target Auditor",
                                        "password", "TargetStrong!2026"
                                ))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("userId").asLong();

        Cookie targetCookie = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "target-disable@fdr.org",
                                "password", "TargetStrong!2026"
                        ))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("FDR_SESSION");

        mockMvc.perform(post("/api/auth/users/{id}/disable", targetUserId)
                        .cookie(recSessionCookie)
                        .with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/fdrs").cookie(targetCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginThrottlingInvitationAndPasswordResetWorkEndToEnd() throws Exception {
        InstitutionEntity inst = new InstitutionEntity();
        inst.setCode("INST-AUTH");
        inst.setName("Auth Test Inst");
        inst.setStatus("ACTIVE");
        inst = institutionRepo.save(inst);

        var boot = bootstrapService.initializeSuperAdmin("boot-inv@fdr.org", "Boot Admin");
        bootstrapService.completePasswordSetup(boot.oneTimeActivationToken(), "BootStrong!2026");
        Cookie preCookie = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "boot-inv@fdr.org", "password", "BootStrong!2026"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("FDR_SESSION");
        String mfaSecret = objectMapper.readTree(
                mockMvc.perform(post("/api/auth/mfa/enroll").cookie(preCookie).with(csrf()))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()
        ).get("base32Secret").asText();
        String code = totpService.generateCodeForStep(mfaSecret, Instant.now().getEpochSecond() / 30);
        Cookie adminCookie = mockMvc.perform(post("/api/auth/mfa/verify")
                        .cookie(preCookie).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("totpCode", code))))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("FDR_SESSION");

        String invToken = objectMapper.readTree(
                mockMvc.perform(post("/api/auth/invitations")
                                .cookie(adminCookie)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "email", "auditor@inst.org",
                                        "institutionId", inst.getId(),
                                        "roleName", "AUDITOR"
                                ))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("invitationToken").asText();

        mockMvc.perform(post("/api/auth/invitations/accept")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", invToken,
                                "fullName", "Auditor One",
                                "password", "AuditStrong!2026"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Reusing invitation token must fail
        mockMvc.perform(post("/api/auth/invitations/accept")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", invToken,
                                "fullName", "Auditor Two",
                                "password", "AuditStrong!2026"
                        ))))
                .andExpect(status().isBadRequest());

        // 3 failed logins trigger lockout (429)
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "auditor@inst.org",
                                    "password", "WrongPass!2026"
                            ))))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "auditor@inst.org",
                                "password", "AuditStrong!2026"
                        ))))
                .andExpect(status().isTooManyRequests());

        // Generic password reset request works for unknown and known emails
        mockMvc.perform(post("/api/auth/password-reset/request")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "nobody@inst.org"))))
                .andExpect(status().isAccepted());

        String resetToken = authService.requestPasswordReset("auditor@inst.org").orElseThrow();
        mockMvc.perform(post("/api/auth/password-reset/confirm")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "NewAuditStrong!2026"
                        ))))
                .andExpect(status().isNoContent());

        // Reusing reset token must fail
        mockMvc.perform(post("/api/auth/password-reset/confirm")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "NewAuditStrong!2026"
                        ))))
                .andExpect(status().isBadRequest());

        assertThat(securityEventRepo.findByEventTypeOrderByCreatedAtDesc("ACCOUNT_LOCKED")).isNotEmpty();
        assertThat(authEventRepo.findAll()).isNotEmpty();
    }
}
