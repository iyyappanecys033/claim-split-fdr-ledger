package com.fdrledger.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fdrledger.domain.model.UserStatus;
import com.fdrledger.persistence.entity.*;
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
import java.time.LocalDate;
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
        "spring.datasource.url=jdbc:h2:mem:fdr_p4_authz;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "fdr.auth.demo-enabled=false",
        "fdr.auth.bootstrap-enabled=false",
        "fdr.auth.max-failed-login-attempts=3",
        "fdr.auth.lockout-minutes=15"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class Phase4AuthorizationIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepo;
    @Autowired RoleRepository roleRepo;
    @Autowired UserRoleRepository userRoleRepo;
    @Autowired InstitutionRepository institutionRepo;
    @Autowired UserInstitutionRepository userInstitutionRepo;
    @Autowired PasswordPolicyService passwordService;
    @Autowired SecurityEventRepository securityEventRepo;
    @Autowired AuthenticationEventRepository authEventRepo;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private InstitutionEntity createInstitution(String code) {
        InstitutionEntity inst = new InstitutionEntity();
        inst.setCode(code);
        inst.setName("Verified " + code);
        inst.setStatus("ACTIVE");
        return institutionRepo.save(inst);
    }

    @Autowired MfaCredentialRepository mfaRepo;
    @Autowired AesGcmCryptoService cryptoService;
    @Autowired TotpService totpService;

    private UserEntity createActiveUser(String email, String roleName, InstitutionEntity... institutions) {
        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setFullName(email);
        user.setPasswordHash(passwordService.encodeAndValidate("StrongPass!2026"));
        user.setStatus(UserStatus.ACTIVE);
        boolean mfaMandatory = "INSTITUTION_ADMIN".equals(roleName) || "SUPER_ADMIN".equals(roleName);
        user.setMfaEnabled(mfaMandatory);
        user = userRepo.save(user);

        if (mfaMandatory) {
            MfaCredentialEntity cred = new MfaCredentialEntity();
            cred.setUserId(user.getId());
            cred.setSecretCiphertext(cryptoService.encrypt("JBSWY3DPEHPK3PXP"));
            cred.setRecoveryHashesJson("[]");
            cred.setVerifiedAt(Instant.now());
            mfaRepo.save(cred);
        }

        RoleEntity role = roleRepo.findByName(roleName).orElseThrow();
        UserRoleEntity ur = new UserRoleEntity();
        ur.setUserId(user.getId());
        ur.setRoleId(role.getId());
        userRoleRepo.save(ur);

        for (int i = 0; i < institutions.length; i++) {
            UserInstitutionEntity ui = new UserInstitutionEntity();
            ui.setUserId(user.getId());
            ui.setInstitutionId(institutions[i].getId());
            ui.setStatus("ACTIVE");
            ui.setPrimary(i == 0);
            userInstitutionRepo.save(ui);
        }
        return user;
    }

    private Cookie loginAs(String email) throws Exception {
        UserEntity user = userRepo.findByEmailIgnoreCase(email).orElseThrow();
        Map<String, Object> body = user.isMfaEnabled()
                ? Map.of("email", email, "password", "StrongPass!2026",
                        "mfaCode", totpService.generateCodeForStep("JBSWY3DPEHPK3PXP", Instant.now().getEpochSecond() / 30))
                : Map.of("email", email, "password", "StrongPass!2026");

        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie = res.getResponse().getCookie("FDR_SESSION");
        assertThat(cookie).isNotNull();
        return cookie;
    }

    @Test
    void rbacEnforcesDbPermissionsAndImmediateRoleRevocation() throws Exception {
        InstitutionEntity instA = createInstitution("INST-A");
        UserEntity instUser = createActiveUser("usera@insta.org", "INSTITUTION_USER", instA);
        createActiveUser("auditor@reg.org", "AUDITOR");

        Cookie userCookie = loginAs("usera@insta.org");
        Cookie auditorCookie = loginAs("auditor@reg.org");

        // INSTITUTION_USER can register FDR
        mockMvc.perform(post("/api/fdrs")
                        .cookie(userCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("institutionId", "INST-A", "fdrRefNo", "FDR-1"))))
                .andExpect(status().isCreated());

        // AUDITOR can read FDRs & verify ledger, but cannot register FDR (403)
        mockMvc.perform(get("/api/fdrs").cookie(auditorCookie)).andExpect(status().isOk());
        mockMvc.perform(get("/api/ledger/verify").cookie(auditorCookie)).andExpect(status().isOk());
        mockMvc.perform(post("/api/fdrs")
                        .cookie(auditorCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("institutionId", "INST-A", "fdrRefNo", "FDR-2"))))
                .andExpect(status().isForbidden());

        // Revoke INSTITUTION_USER's role in DB -> immediate 403 on next request without re-login
        RoleEntity role = roleRepo.findByName("INSTITUTION_USER").orElseThrow();
        UserRoleEntity ur = userRoleRepo.findById(new UserRoleId(instUser.getId(), role.getId())).orElseThrow();
        ur.setRevokedAt(Instant.now());
        userRoleRepo.save(ur);

        mockMvc.perform(get("/api/fdrs").cookie(userCookie)).andExpect(status().isForbidden());
        assertThat(securityEventRepo.findByEventTypeOrderByCreatedAtDesc("AUTHORIZATION_DENIED")).isNotEmpty();
    }

    @Test
    void tenantIsolationPreventsIdorBolaAndEnforcesMembershipRevocationAndMultiTenantSwitch() throws Exception {
        InstitutionEntity instA = createInstitution("INST-A");
        InstitutionEntity instB = createInstitution("INST-B");
        UserEntity userA = createActiveUser("a@insta.org", "INSTITUTION_USER", instA);
        createActiveUser("b@instb.org", "INSTITUTION_USER", instB);
        createActiveUser("multi@ab.org", "INSTITUTION_USER", instA, instB);

        Cookie cookieA = loginAs("a@insta.org");
        Cookie cookieB = loginAs("b@instb.org");
        Cookie cookieMulti = loginAs("multi@ab.org");

        // User B creates an instrument in INST-B
        MvcResult bCreate = mockMvc.perform(post("/api/fdrs")
                        .cookie(cookieB)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("institutionId", "INST-B", "fdrRefNo", "FDR-B-1"))))
                .andExpect(status().isCreated())
                .andReturn();
        Long fdrBId = objectMapper.readTree(bCreate.getResponse().getContentAsString()).get("id").asLong();

        // User A cannot register for INST-B (spoofed body institutionId -> 403)
        mockMvc.perform(post("/api/fdrs")
                        .cookie(cookieA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("institutionId", "INST-B", "fdrRefNo", "FDR-SPOOF"))))
                .andExpect(status().isForbidden());

        // User A cannot list INST-B instruments
        mockMvc.perform(get("/api/fdrs").cookie(cookieA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // User A cannot access INST-B instrument by path ID (404, no existence leak) or submit claim
        mockMvc.perform(get("/api/fdrs/{id}", fdrBId).cookie(cookieA)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/fdrs/{id}/claims", fdrBId)
                        .cookie(cookieA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fdrRefNo", "FDR-B-1",
                                "bankCode", "HDFC",
                                "amountPaise", 100000L,
                                "maturityDate", LocalDate.now().plusDays(30).toString()
                        ))))
                .andExpect(status().isNotFound());

        // Multi-institution user cannot select an unauthorized institution (403)
        InstitutionEntity instC = createInstitution("INST-C");
        mockMvc.perform(post("/api/auth/active-institution")
                        .cookie(cookieMulti)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("institutionId", instC.getId()))))
                .andExpect(status().isForbidden());

        // Multi-institution user switches to INST-B and can see FDR-B-1
        mockMvc.perform(post("/api/auth/active-institution")
                        .cookie(cookieMulti)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("institutionId", instB.getId()))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/fdrs/{id}", fdrBId).cookie(cookieMulti)).andExpect(status().isOk());

        // Revoking User A's membership immediately blocks access
        UserInstitutionEntity memA = userInstitutionRepo.findByUserIdAndInstitutionId(userA.getId(), instA.getId()).orElseThrow();
        memA.setStatus("REVOKED");
        memA.setRevokedAt(Instant.now());
        userInstitutionRepo.save(memA);
        mockMvc.perform(get("/api/fdrs").cookie(cookieA)).andExpect(status().isForbidden());

        assertThat(securityEventRepo.findByEventTypeOrderByCreatedAtDesc("CROSS_TENANT_ACCESS_ATTEMPT")).isNotEmpty();
    }

    @Test
    void invitationAndUserDisableAuthorizationEnforceScopeAndPreventPrivilegeEscalation() throws Exception {
        InstitutionEntity instA = createInstitution("INST-A");
        InstitutionEntity instB = createInstitution("INST-B");
        createActiveUser("admin-a@insta.org", "INSTITUTION_ADMIN", instA);
        UserEntity userA = createActiveUser("user-a@insta.org", "INSTITUTION_USER", instA);
        UserEntity userB = createActiveUser("user-b@instb.org", "INSTITUTION_USER", instB);
        UserEntity auditor = createActiveUser("auditor@reg.org", "AUDITOR");

        Cookie adminACookie = loginAs("admin-a@insta.org");
        Cookie userACookie = loginAs("user-a@insta.org");
        Cookie userBCookie = loginAs("user-b@instb.org");

        // Ordinary INSTITUTION_USER cannot invite or disable (403)
        mockMvc.perform(post("/api/auth/invitations")
                        .cookie(userACookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "x@insta.org", "institutionId", instA.getId(), "roleName", "INSTITUTION_USER"
                        ))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/users/{id}/disable", userB.getId())
                        .cookie(userACookie)
                        .with(csrf()))
                .andExpect(status().isForbidden());

        // INSTITUTION_ADMIN cannot invite AUDITOR or invite for INST-B (403)
        mockMvc.perform(post("/api/auth/invitations")
                        .cookie(adminACookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "esc@insta.org", "institutionId", instA.getId(), "roleName", "AUDITOR"
                        ))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/invitations")
                        .cookie(adminACookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "cross@instb.org", "institutionId", instB.getId(), "roleName", "INSTITUTION_USER"
                        ))))
                .andExpect(status().isForbidden());

        // INSTITUTION_ADMIN can invite INSTITUTION_USER for INST-A; concurrent acceptance succeeds once
        String invToken = objectMapper.readTree(
                mockMvc.perform(post("/api/auth/invitations")
                                .cookie(adminACookie)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "email", "new-a@insta.org", "institutionId", instA.getId(), "roleName", "INSTITUTION_USER"
                                ))))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("invitationToken").asText();

        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> statuses = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            statuses.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/auth/invitations/accept")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "token", invToken, "fullName", "New User", "password", "StrongPass!2026"
                                ))))
                        .andReturn().getResponse().getStatus();
            }));
        }
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        int createdCount = 0;
        for (Future<Integer> f : statuses) {
            if (f.get(10, TimeUnit.SECONDS) == 201) createdCount++;
        }
        pool.shutdown();
        assertThat(createdCount).isEqualTo(1);

        // INSTITUTION_ADMIN cannot disable INST-B user or AUDITOR (403)
        mockMvc.perform(post("/api/auth/users/{id}/disable", userB.getId()).cookie(adminACookie).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/users/{id}/disable", auditor.getId()).cookie(adminACookie).with(csrf()))
                .andExpect(status().isForbidden());

        // INSTITUTION_ADMIN can disable userA in INST-A -> revokes userA session
        mockMvc.perform(post("/api/auth/users/{id}/disable", userA.getId()).cookie(adminACookie).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/fdrs").cookie(userACookie)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/fdrs").cookie(userBCookie)).andExpect(status().isOk());
    }

    @Test
    void lockoutExpiryAndEightHourMaxSessionLifetimeAreEnforced() throws Exception {
        InstitutionEntity instA = createInstitution("INST-A");
        UserEntity user = createActiveUser("lock@insta.org", "INSTITUTION_USER", instA);

        // Trigger lockout (3 failures)
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "lock@insta.org", "password", "WrongPass!2026"
                            ))))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "lock@insta.org", "password", "StrongPass!2026"
                        ))))
                .andExpect(status().isTooManyRequests());

        // Simulate lockout expiry -> login succeeds
        user.setLockedUntil(Instant.now().minusSeconds(5));
        userRepo.save(user);
        MvcResult okLogin = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "lock@insta.org", "password", "StrongPass!2026"
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        Cookie sessionCookie = okLogin.getResponse().getCookie("FDR_SESSION");
        assertThat(sessionCookie).isNotNull();

        // 8-hour maximum session lifetime test against real SPRING_SESSION row
        jdbcTemplate.update("UPDATE SPRING_SESSION SET CREATION_TIME = ?", Instant.now().minusSeconds(29_000).toEpochMilli());
        mockMvc.perform(get("/api/fdrs").cookie(sessionCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Maximum session lifetime exceeded"));
    }
}
