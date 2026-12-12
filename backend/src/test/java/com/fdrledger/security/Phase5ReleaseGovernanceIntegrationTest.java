package com.fdrledger.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fdrledger.api.dto.ApiDtos.*;
import com.fdrledger.domain.model.*;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.persistence.entity.*;
import com.fdrledger.persistence.repository.*;
import com.fdrledger.service.BankVerifierService.BankVerifierProvisionResult;
import com.fdrledger.service.ReleaseEvidenceService.MachineBankEvidenceRequest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:fdr_p5_gov;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "fdr.auth.demo-enabled=false",
        "fdr.auth.bootstrap-enabled=false",
        "fdr.auth.max-failed-login-attempts=5",
        "fdr.auth.lockout-minutes=15"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class Phase5ReleaseGovernanceIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CanonicalJsonService canonicalJsonService;
    @Autowired UserRepository userRepo;
    @Autowired RoleRepository roleRepo;
    @Autowired UserRoleRepository userRoleRepo;
    @Autowired InstitutionRepository institutionRepo;
    @Autowired UserInstitutionRepository userInstitutionRepo;
    @Autowired MfaCredentialRepository mfaRepo;
    @Autowired AesGcmCryptoService cryptoService;
    @Autowired TotpService totpService;
    @Autowired PasswordPolicyService passwordService;
    @Autowired DecisionLedgerRepository ledgerRepo;
    @Autowired SecurityEventRepository securityEventRepo;
    @Autowired BankVerifierRepository bankVerifierRepo;
    @Autowired ReleaseEvidenceRepository releaseEvidenceRepo;
    @Autowired FdrInstrumentRepository instrumentRepo;

    private InstitutionEntity createInstitution(String code) {
        InstitutionEntity inst = new InstitutionEntity();
        inst.setCode(code);
        inst.setName("Verified " + code);
        inst.setStatus("ACTIVE");
        return institutionRepo.save(inst);
    }

    private UserEntity createActiveUser(String email, String roleName, InstitutionEntity... institutions) {
        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setFullName(email);
        user.setPasswordHash(passwordService.encodeAndValidate("StrongPass!2026"));
        user.setStatus(UserStatus.ACTIVE);
        boolean mfaMandatory = "INSTITUTION_ADMIN".equals(roleName)
                || "SUPER_ADMIN".equals(roleName)
                || "SECURITY_ADMIN".equals(roleName)
                || "REGULATOR_APPROVER".equals(roleName);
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

        assignRole(user.getId(), roleName);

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

    private void assignRole(Long userId, String roleName) {
        RoleEntity role = roleRepo.findByName(roleName).orElseThrow();
        UserRoleEntity ur = new UserRoleEntity();
        ur.setUserId(userId);
        ur.setRoleId(role.getId());
        userRoleRepo.save(ur);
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

    private Long createInstrumentAndClaim(Cookie instCookie, String instCode, String fdrRefNo) throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/fdrs")
                        .cookie(instCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateInstrumentRequest(instCode, fdrRefNo))))
                .andExpect(status().isCreated())
                .andReturn();
        Long instId = objectMapper.readValue(createRes.getResponse().getContentAsString(), InstrumentSummaryResponse.class).id();

        SubmitClaimRequest claim = new SubmitClaimRequest(
                fdrRefNo, "HDFC", 500_000L, LocalDate.now().minusDays(10), LocalDate.now().plusDays(120)
        );
        mockMvc.perform(post("/api/fdrs/{id}/claims", instId)
                        .cookie(instCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(claim)))
                .andExpect(status().isCreated());
        return instId;
    }

    private String signEvidenceEnvelope(
            String secret,
            String keyId,
            Instant signedTs,
            String idempotencyKey,
            MachineBankEvidenceRequest req
    ) {
        Map<String, Object> envelope = Map.of(
                "method", "POST",
                "path", "/api/bank/release-evidence",
                "keyId", keyId,
                "signedTimestamp", signedTs.toString(),
                "idempotencyKey", idempotencyKey,
                "body", req
        );
        return canonicalJsonService.hmacSha256Hex(secret, canonicalJsonService.toCanonicalJson(envelope));
    }

    private BankVerifierProvisionResult provisionBankKey(Cookie adminCookie, String bankCode, String keyId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/bank-verifiers")
                        .cookie(adminCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bankCode", bankCode,
                                "keyId", keyId
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readValue(res.getResponse().getContentAsString(), BankVerifierProvisionResult.class);
    }

    @Test
    void bankVerifierKeyLifecycleAndAttestationVerification() throws Exception {
        InstitutionEntity instA = createInstitution("INST-5A");
        createActiveUser("admin5a@fdr.local", "SUPER_ADMIN");
        createActiveUser("user5a@inst.local", "INSTITUTION_USER", instA);

        Cookie adminCookie = loginAs("admin5a@fdr.local");
        Cookie userCookie = loginAs("user5a@inst.local");

        // Institution user cannot provision bank verifier keys
        mockMvc.perform(post("/api/bank-verifiers")
                        .cookie(userCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bankCode", "HDFC", "keyId", "hdfc-rogue"))))
                .andExpect(status().isForbidden());

        BankVerifierProvisionResult key1 = provisionBankKey(adminCookie, "HDFC", "hdfc-k1");
        assertThat(key1.oneTimeHmacSecret()).hasSize(64);

        // GET /api/bank-verifiers never exposes secrets
        mockMvc.perform(get("/api/bank-verifiers").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(key1.oneTimeHmacSecret()))));

        Long instrumentId = createInstrumentAndClaim(userCookie, "INST-5A", "FDR-5A-1");
        AttestationRequest att = new AttestationRequest(
                instrumentId, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        String canonical = canonicalJsonService.toCanonicalJson(att);
        String validSig = canonicalJsonService.hmacSha256Hex(key1.oneTimeHmacSecret(), canonical);

        // Missing X-Bank-Key-Id fails closed in non-demo mode
        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", validSig)
                        .header("Idempotency-Key", "idem-5a-nokey")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isUnauthorized());

        // Invalid signature fails
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k1")
                        .header("X-Attestation-Signature", "0000bad")
                        .header("Idempotency-Key", "idem-5a-badsig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isUnauthorized());

        // Valid bank-keyed signature succeeds
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k1")
                        .header("X-Attestation-Signature", validSig)
                        .header("Idempotency-Key", "idem-5a-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("ACTIVE"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        // Idempotent replay
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k1")
                        .header("X-Attestation-Signature", validSig)
                        .header("Idempotency-Key", "idem-5a-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        // Stale attestation fails with 409
        AttestationRequest stale = new AttestationRequest(
                instrumentId, Instant.parse("2026-11-30T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        String staleSig = canonicalJsonService.hmacSha256Hex(key1.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(stale));
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k1")
                        .header("X-Attestation-Signature", staleSig)
                        .header("Idempotency-Key", "idem-5a-stale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(stale)))
                .andExpect(status().isConflict());

        // Rotate key and revoke old key
        MvcResult rotRes = mockMvc.perform(post("/api/bank-verifiers/hdfc-k1/rotate")
                        .cookie(adminCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newKeyId", "hdfc-k2", "overlapHours", 1))))
                .andExpect(status().isOk())
                .andReturn();
        BankVerifierProvisionResult key2 = objectMapper.readValue(rotRes.getResponse().getContentAsString(), BankVerifierProvisionResult.class);

        mockMvc.perform(post("/api/bank-verifiers/hdfc-k1/revoke")
                        .cookie(adminCookie)
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));

        AttestationRequest newer = new AttestationRequest(
                instrumentId, Instant.parse("2026-12-02T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        String newerCanon = canonicalJsonService.toCanonicalJson(newer);

        // Revoked key fails
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k1")
                        .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(key1.oneTimeHmacSecret(), newerCanon))
                        .header("Idempotency-Key", "idem-5a-revoked")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newer)))
                .andExpect(status().isUnauthorized());

        // New rotated key succeeds
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k2")
                        .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(key2.oneTimeHmacSecret(), newerCanon))
                        .header("Idempotency-Key", "idem-5a-newkey")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newer)))
                .andExpect(status().isOk());

        // Expired key fails
        BankVerifierEntity expired = bankVerifierRepo.findByKeyId("hdfc-k2").orElseThrow();
        expired.setValidUntil(Instant.now().minus(1, ChronoUnit.MINUTES));
        bankVerifierRepo.save(expired);

        AttestationRequest expiredAtt = new AttestationRequest(
                instrumentId, Instant.parse("2026-12-03T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-k2")
                        .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(
                                key2.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(expiredAtt)))
                        .header("Idempotency-Key", "idem-5a-expired")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(expiredAtt)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void fullThreePersonGovernanceAndNegativeSodAndEvidenceChecks() throws Exception {
        InstitutionEntity instA = createInstitution("INST-5C");
        InstitutionEntity instB = createInstitution("INST-5C-OTHER");

        createActiveUser("admin@fdr.local", "SUPER_ADMIN");
        createActiveUser("requester@inst.local", "INSTITUTION_USER", instA);
        createActiveUser("reviewer@reg.local", "REGULATOR_REVIEWER");
        createActiveUser("approver@reg.local", "REGULATOR_APPROVER");
        createActiveUser("bankA@bank.local", "BANK_VERIFIER", instA);
        createActiveUser("bankB@bank.local", "BANK_VERIFIER", instB);
        UserEntity multiRoleUser = createActiveUser("multi@fdr.local", "INSTITUTION_USER", instA);
        assignRole(multiRoleUser.getId(), "REGULATOR_REVIEWER");
        assignRole(multiRoleUser.getId(), "REGULATOR_APPROVER");
        MfaCredentialEntity multiMfa = new MfaCredentialEntity();
        multiMfa.setUserId(multiRoleUser.getId());
        multiMfa.setSecretCiphertext(cryptoService.encrypt("JBSWY3DPEHPK3PXP"));
        multiMfa.setRecoveryHashesJson("[]");
        multiMfa.setVerifiedAt(Instant.now());
        mfaRepo.save(multiMfa);
        multiRoleUser.setMfaEnabled(true);
        userRepo.save(multiRoleUser);

        Cookie adminCookie = loginAs("admin@fdr.local");
        Cookie reqCookie = loginAs("requester@inst.local");
        Cookie revCookie = loginAs("reviewer@reg.local");
        Cookie appCookie = loginAs("approver@reg.local");
        Cookie bankACookie = loginAs("bankA@bank.local");
        Cookie bankBCookie = loginAs("bankB@bank.local");
        Cookie multiCookie = loginAs("multi@fdr.local");

        BankVerifierProvisionResult bankKey = provisionBankKey(adminCookie, "HDFC", "hdfc-gov-1");
        Long instrumentId = createInstrumentAndClaim(reqCookie, "INST-5C", "FDR-GOV-1");

        // Attest instrument cleanly
        AttestationRequest att = new AttestationRequest(
                instrumentId, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-gov-1")
                        .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(
                                bankKey.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(att)))
                        .header("Idempotency-Key", "idem-gov-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("ACTIVE"));

        // Institution user cannot submit bank release evidence
        mockMvc.perform(post("/api/fdrs/{id}/release-evidence", instrumentId)
                        .cookie(reqCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceType", "BANK_LIEN_DISCHARGE",
                                "payloadDigest", "abc123"
                        ))))
                .andExpect(status().isForbidden());

        // Cross-institution BANK_VERIFIER is denied (404 anti-enumeration)
        mockMvc.perform(post("/api/fdrs/{id}/release-evidence", instrumentId)
                        .cookie(bankBCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceType", "BANK_LIEN_DISCHARGE",
                                "payloadDigest", "abc123"
                        ))))
                .andExpect(status().isNotFound());

        // Multi-role user requests release -> cannot review own request (403 SoD)
        Long multiInstId = createInstrumentAndClaim(reqCookie, "INST-5C", "FDR-MULTI-1");
        AttestationRequest multiAtt = new AttestationRequest(
                multiInstId, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-gov-1")
                        .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(
                                bankKey.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(multiAtt)))
                        .header("Idempotency-Key", "idem-multi-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(multiAtt)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/fdrs/{id}/release-request", multiInstId)
                        .cookie(multiCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"multi-req\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/fdrs/{id}/release-review", multiInstId)
                        .cookie(multiCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "self-review"))))
                .andExpect(status().isForbidden());

        // Standard 3-person flow on instrumentId:
        // 1. Requester requests release
        mockMvc.perform(post("/api/fdrs/{id}/release-request", instrumentId)
                        .cookie(reqCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"maturity release\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("RELEASE_REQUESTED"));

        // Approving before review fails with 409
        mockMvc.perform(post("/api/fdrs/{id}/release-decision", instrumentId)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "premature"))))
                .andExpect(status().isConflict());

        // 2. Independent reviewer approves review
        mockMvc.perform(post("/api/fdrs/{id}/release-review", instrumentId)
                        .cookie(revCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "docs verified"))))
                .andExpect(status().isOk());

        // Reviewer == Approver is blocked (403 SoD)
        UserEntity revUser = userRepo.findByEmailIgnoreCase("reviewer@reg.local").orElseThrow();
        assignRole(revUser.getId(), "REGULATOR_APPROVER");
        MfaCredentialEntity revMfa = new MfaCredentialEntity();
        revMfa.setUserId(revUser.getId());
        revMfa.setSecretCiphertext(cryptoService.encrypt("JBSWY3DPEHPK3PXP"));
        revMfa.setRecoveryHashesJson("[]");
        revMfa.setVerifiedAt(Instant.now());
        mfaRepo.save(revMfa);
        revUser.setMfaEnabled(true);
        userRepo.save(revUser);
        Cookie revAsAppCookie = loginAs("reviewer@reg.local");
        mockMvc.perform(post("/api/fdrs/{id}/release-decision", instrumentId)
                        .cookie(revAsAppCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "reviewer-self-approve"))))
                .andExpect(status().isForbidden());

        // Approving without verified bank evidence fails with 409
        mockMvc.perform(post("/api/fdrs/{id}/release-decision", instrumentId)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "no evidence yet"))))
                .andExpect(status().isConflict());

        // 3. Machine bank submits verified evidence, then revokes it -> approval blocked (409)
        MachineBankEvidenceRequest evReq = new MachineBankEvidenceRequest(
                instrumentId, "HDFC", "BANK_LIEN_DISCHARGE", "sha256-discharge-1", "ok",
                Instant.now().plus(1, ChronoUnit.DAYS)
        );
        Instant signedTs = Instant.now();
        String evIdem = "idem-ev-gov-1";
        MvcResult evRes = mockMvc.perform(post("/api/bank/release-evidence")
                        .header("X-Bank-Key-Id", "hdfc-gov-1")
                        .header("X-Signed-Timestamp", signedTs.toString())
                        .header("Idempotency-Key", evIdem)
                        .header("X-Attestation-Signature", signEvidenceEnvelope(
                                bankKey.oneTimeHmacSecret(), "hdfc-gov-1", signedTs, evIdem, evReq))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(evReq)))
                .andExpect(status().isCreated())
                .andReturn();
        Long evId = objectMapper.readTree(evRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/fdrs/{id}/release-evidence/{evId}/revoke", instrumentId, evId)
                        .cookie(bankACookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"retracted\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("REVOKED"));

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", instrumentId)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "revoked evidence"))))
                .andExpect(status().isConflict());

        // Re-submit valid bank evidence
        mockMvc.perform(post("/api/fdrs/{id}/release-evidence", instrumentId)
                        .cookie(bankACookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceType", "BANK_RELEASE_CONFIRMATION",
                                "payloadDigest", "sha256-discharge-2"
                        ))))
                .andExpect(status().isCreated());

        // 4. Final approver approves -> RELEASED
        mockMvc.perform(post("/api/fdrs/{id}/release-decision", instrumentId)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "all gates satisfied"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("RELEASED"));

        // Verify unbroken cryptographic decision ledger chain
        mockMvc.perform(get("/api/ledger/verify").cookie(appCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));

        assertThat(securityEventRepo.findAll().stream().anyMatch(e -> "SOD_VIOLATION".equals(e.getEventType()))).isTrue();
    }

    @Test
    void disabledActorAtApprovalTimeAndConcurrentApprovalAreBlockedFailClosed() throws Exception {
        InstitutionEntity instA = createInstitution("INST-5D");
        createActiveUser("admin5d@fdr.local", "SUPER_ADMIN");
        UserEntity requester = createActiveUser("req5d@inst.local", "INSTITUTION_USER", instA);
        createActiveUser("rev5d@reg.local", "REGULATOR_REVIEWER");
        createActiveUser("app5d1@reg.local", "REGULATOR_APPROVER");
        createActiveUser("app5d2@reg.local", "REGULATOR_APPROVER");
        createActiveUser("bank5d@bank.local", "BANK_VERIFIER", instA);

        Cookie reqCookie = loginAs("req5d@inst.local");
        Cookie revCookie = loginAs("rev5d@reg.local");
        Cookie app1Cookie = loginAs("app5d1@reg.local");
        Cookie app2Cookie = loginAs("app5d2@reg.local");
        Cookie bankCookie = loginAs("bank5d@bank.local");
        Cookie adminCookie = loginAs("admin5d@fdr.local");

        BankVerifierProvisionResult bankKey = provisionBankKey(adminCookie, "HDFC", "hdfc-5d-1");
        Long id1 = createInstrumentAndClaim(reqCookie, "INST-5D", "FDR-5D-1");
        Long id2 = createInstrumentAndClaim(reqCookie, "INST-5D", "FDR-5D-2");

        for (Long id : List.of(id1, id2)) {
            AttestationRequest att = new AttestationRequest(
                    id, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                    LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
            );
            mockMvc.perform(post("/api/attestations")
                            .header("X-Bank-Key-Id", "hdfc-5d-1")
                            .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(
                                    bankKey.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(att)))
                            .header("Idempotency-Key", "idem-5d-" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(att)))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/fdrs/{id}/release-request", id)
                            .cookie(reqCookie)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"release\"}"))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/fdrs/{id}/release-review", id)
                            .cookie(revCookie)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "reviewed"))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/fdrs/{id}/release-evidence", id)
                            .cookie(bankCookie)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "evidenceType", "BANK_RELEASE_CONFIRMATION",
                                    "payloadDigest", "digest-" + id
                            ))))
                    .andExpect(status().isCreated());
        }

        // Concurrent approval race on id1: only 1 succeeds (200), 1 fails (409)
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (Cookie c : List.of(app1Cookie, app2Cookie)) {
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/fdrs/{id}/release-decision", id1)
                                .cookie(c)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "concurrent"))))
                        .andReturn().getResponse().getStatus();
            }));
        }
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) {
            statuses.add(f.get(10, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);

        // Disable requester before approval of id2 -> fails closed (409)
        requester.setStatus(UserStatus.DISABLED);
        userRepo.save(requester);

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", id2)
                        .cookie(app1Cookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "disabled requester"))))
                .andExpect(status().isConflict());
    }

    @Test
    void machineBankEvidenceReplayFreshnessConcurrencyAndBankBinding() throws Exception {
        InstitutionEntity inst = createInstitution("INST-5H-EV");
        createActiveUser("admin5h@fdr.local", "SUPER_ADMIN");
        createActiveUser("user5h@inst.local", "INSTITUTION_USER", inst);

        Cookie adminCookie = loginAs("admin5h@fdr.local");
        Cookie userCookie = loginAs("user5h@inst.local");

        BankVerifierProvisionResult hdfcKey = provisionBankKey(adminCookie, "HDFC", "hdfc-5h-1");
        BankVerifierProvisionResult sbiKey = provisionBankKey(adminCookie, "SBI", "sbi-5h-1");

        Long instrumentId = createInstrumentAndClaim(userCookie, "INST-5H-EV", "FDR-5H-EV-1");
        AttestationRequest att = new AttestationRequest(
                instrumentId, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Bank-Key-Id", "hdfc-5h-1")
                        .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(
                                hdfcKey.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(att)))
                        .header("Idempotency-Key", "idem-5h-att-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk());

        // 1. Expired signed timestamp -> 401
        MachineBankEvidenceRequest evReq = new MachineBankEvidenceRequest(
                instrumentId, "HDFC", "BANK_LIEN_DISCHARGE", "digest-5h-1", "ok",
                Instant.now().plus(1, ChronoUnit.DAYS)
        );
        Instant staleTs = Instant.now().minusSeconds(600);
        mockMvc.perform(post("/api/bank/release-evidence")
                        .header("X-Bank-Key-Id", "hdfc-5h-1")
                        .header("X-Signed-Timestamp", staleTs.toString())
                        .header("Idempotency-Key", "idem-5h-stale-ts")
                        .header("X-Attestation-Signature", signEvidenceEnvelope(
                                hdfcKey.oneTimeHmacSecret(), "hdfc-5h-1", staleTs, "idem-5h-stale-ts", evReq))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(evReq)))
                .andExpect(status().isUnauthorized());

        // 2. Bank verifier code differing from latest attested bank code -> 403
        MachineBankEvidenceRequest wrongBankReq = new MachineBankEvidenceRequest(
                instrumentId, "SBI", "BANK_LIEN_DISCHARGE", "digest-5h-wrong", "wrong bank",
                Instant.now().plus(1, ChronoUnit.DAYS)
        );
        Instant nowTs = Instant.now();
        mockMvc.perform(post("/api/bank/release-evidence")
                        .header("X-Bank-Key-Id", "sbi-5h-1")
                        .header("X-Signed-Timestamp", nowTs.toString())
                        .header("Idempotency-Key", "idem-5h-wrong-bank")
                        .header("X-Attestation-Signature", signEvidenceEnvelope(
                                sbiKey.oneTimeHmacSecret(), "sbi-5h-1", nowTs, "idem-5h-wrong-bank", wrongBankReq))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongBankReq)))
                .andExpect(status().isForbidden());
        assertThat(releaseEvidenceRepo.findByInstrumentIdOrderByIdDesc(instrumentId)).isEmpty();

        // 3. Valid signed machine evidence submission + duplicate idempotency key replay
        MvcResult firstRes = mockMvc.perform(post("/api/bank/release-evidence")
                        .header("X-Bank-Key-Id", "hdfc-5h-1")
                        .header("X-Signed-Timestamp", nowTs.toString())
                        .header("Idempotency-Key", "idem-5h-ev-1")
                        .header("X-Attestation-Signature", signEvidenceEnvelope(
                                hdfcKey.oneTimeHmacSecret(), "hdfc-5h-1", nowTs, "idem-5h-ev-1", evReq))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(evReq)))
                .andExpect(status().isCreated())
                .andReturn();
        long firstEvId = objectMapper.readTree(firstRes.getResponse().getContentAsString()).get("id").asLong();
        long ledgerCountAfterFirst = ledgerRepo.count();

        MvcResult replayRes = mockMvc.perform(post("/api/bank/release-evidence")
                        .header("X-Bank-Key-Id", "hdfc-5h-1")
                        .header("X-Signed-Timestamp", nowTs.toString())
                        .header("Idempotency-Key", "idem-5h-ev-1")
                        .header("X-Attestation-Signature", signEvidenceEnvelope(
                                hdfcKey.oneTimeHmacSecret(), "hdfc-5h-1", nowTs, "idem-5h-ev-1", evReq))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(evReq)))
                .andExpect(status().isCreated())
                .andReturn();
        assertThat(objectMapper.readTree(replayRes.getResponse().getContentAsString()).get("id").asLong()).isEqualTo(firstEvId);
        assertThat(releaseEvidenceRepo.findByInstrumentIdOrderByIdDesc(instrumentId)).hasSize(1);
        assertThat(ledgerRepo.count()).isEqualTo(ledgerCountAfterFirst);

        // 4. Concurrent duplicate machine evidence submissions -> single row, same ID
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> concurrentIds = new ArrayList<>();
        String concKey = "idem-5h-ev-conc";
        Instant concTs = Instant.now();
        String concSig = signEvidenceEnvelope(hdfcKey.oneTimeHmacSecret(), "hdfc-5h-1", concTs, concKey, evReq);
        String bodyJson = objectMapper.writeValueAsString(evReq);

        for (int i = 0; i < threads; i++) {
            concurrentIds.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                MvcResult res = mockMvc.perform(post("/api/bank/release-evidence")
                                .header("X-Bank-Key-Id", "hdfc-5h-1")
                                .header("X-Signed-Timestamp", concTs.toString())
                                .header("Idempotency-Key", concKey)
                                .header("X-Attestation-Signature", concSig)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bodyJson))
                        .andExpect(status().isCreated())
                        .andReturn();
                return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
            }));
        }
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        List<Long> returnedIds = new ArrayList<>();
        for (Future<Long> f : concurrentIds) {
            returnedIds.add(f.get(10, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertThat(returnedIds).containsOnly(returnedIds.getFirst());
        assertThat(releaseEvidenceRepo.findByInstrumentIdOrderByIdDesc(instrumentId)).hasSize(2);
    }

    @Test
    void additionalSodAndEvidenceNegativeCases() throws Exception {
        InstitutionEntity inst = createInstitution("INST-5H-NEG");
        createActiveUser("adminneg@fdr.local", "SUPER_ADMIN");
        UserEntity reqAndAppUser = createActiveUser("reqapp@inst.local", "INSTITUTION_USER", inst);
        assignRole(reqAndAppUser.getId(), "REGULATOR_APPROVER");
        MfaCredentialEntity reqAppMfa = new MfaCredentialEntity();
        reqAppMfa.setUserId(reqAndAppUser.getId());
        reqAppMfa.setSecretCiphertext(cryptoService.encrypt("JBSWY3DPEHPK3PXP"));
        reqAppMfa.setRecoveryHashesJson("[]");
        reqAppMfa.setVerifiedAt(Instant.now());
        mfaRepo.save(reqAppMfa);
        reqAndAppUser.setMfaEnabled(true);
        userRepo.save(reqAndAppUser);

        UserEntity req2 = createActiveUser("req2@inst.local", "INSTITUTION_USER", inst);
        createActiveUser("revneg@reg.local", "REGULATOR_REVIEWER");
        createActiveUser("appneg@reg.local", "REGULATOR_APPROVER");
        UserEntity bankUser = createActiveUser("bankneg@bank.local", "BANK_VERIFIER", inst);

        Cookie adminCookie = loginAs("adminneg@fdr.local");
        Cookie reqAppCookie = loginAs("reqapp@inst.local");
        Cookie req2Cookie = loginAs("req2@inst.local");
        Cookie revCookie = loginAs("revneg@reg.local");
        Cookie appCookie = loginAs("appneg@reg.local");
        Cookie bankCookie = loginAs("bankneg@bank.local");

        BankVerifierProvisionResult bankKey = provisionBankKey(adminCookie, "HDFC", "hdfc-neg-1");

        Long inst1 = createInstrumentAndClaim(req2Cookie, "INST-5H-NEG", "FDR-NEG-1");
        Long inst2 = createInstrumentAndClaim(req2Cookie, "INST-5H-NEG", "FDR-NEG-2");
        Long inst3 = createInstrumentAndClaim(req2Cookie, "INST-5H-NEG", "FDR-NEG-3");

        for (Long id : List.of(inst1, inst2, inst3)) {
            AttestationRequest att = new AttestationRequest(
                    id, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                    LocalDate.now().minusDays(10), LocalDate.now().plusDays(120), AttestedStatus.ACTIVE
            );
            mockMvc.perform(post("/api/attestations")
                            .header("X-Bank-Key-Id", "hdfc-neg-1")
                            .header("X-Attestation-Signature", canonicalJsonService.hmacSha256Hex(
                                    bankKey.oneTimeHmacSecret(), canonicalJsonService.toCanonicalJson(att)))
                            .header("Idempotency-Key", "idem-neg-" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(att)))
                    .andExpect(status().isOk());
        }

        // 1. Requester == Approver while reviewer is distinct -> 403 SoD
        mockMvc.perform(post("/api/fdrs/{id}/release-request", inst1)
                        .cookie(reqAppCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"req1\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/fdrs/{id}/release-review", inst1)
                        .cookie(revCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "reviewed"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/fdrs/{id}/release-evidence", inst1)
                        .cookie(bankCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceType", "BANK_RELEASE_CONFIRMATION",
                                "payloadDigest", "digest-neg-1"
                        ))))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/fdrs/{id}/release-decision", inst1)
                        .cookie(reqAppCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "self-approve"))))
                .andExpect(status().isForbidden());
        assertThat(instrumentRepo.findById(inst1).orElseThrow().getLifecycleState())
                .isEqualTo(LifecycleState.RELEASE_REQUESTED);
        assertThat(ledgerRepo.findAll().stream()
                .noneMatch(e -> inst1.equals(e.getInstrumentId()) && "RELEASE_APPROVED".equals(e.getEventType()))).isTrue();

        // 2. Expired release evidence cannot authorize release -> 409
        //    AND 3. Evidence on inst1 cannot authorize inst2 -> 409
        mockMvc.perform(post("/api/fdrs/{id}/release-request", inst2)
                        .cookie(req2Cookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"req2\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/fdrs/{id}/release-review", inst2)
                        .cookie(revCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "reviewed2"))))
                .andExpect(status().isOk());

        // No evidence on inst2 (only inst1 has evidence) -> 409
        mockMvc.perform(post("/api/fdrs/{id}/release-decision", inst2)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "no-ev-inst2"))))
                .andExpect(status().isConflict());

        // Persist expired evidence on inst2 -> still 409
        ReleaseEvidenceEntity expiredEv = new ReleaseEvidenceEntity();
        expiredEv.setInstrumentId(inst2);
        expiredEv.setInstitutionPkId(inst.getId());
        expiredEv.setEvidenceType("BANK_RELEASE_CONFIRMATION");
        expiredEv.setVerificationStatus(ReleaseEvidenceStatus.VERIFIED);
        expiredEv.setVerifiedByPrincipal("USER:" + bankUser.getId());
        expiredEv.setVerifiedByUserId(bankUser.getId());
        expiredEv.setVerifiedAt(Instant.now().minus(2, ChronoUnit.DAYS));
        expiredEv.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        expiredEv.setPayloadDigest("digest-expired-2");
        releaseEvidenceRepo.save(expiredEv);

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", inst2)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "expired-ev"))))
                .andExpect(status().isConflict());
        assertThat(instrumentRepo.findById(inst2).orElseThrow().getLifecycleState())
                .isEqualTo(LifecycleState.RELEASE_REQUESTED);
        assertThat(ledgerRepo.findAll().stream()
                .noneMatch(e -> inst2.equals(e.getInstrumentId()) && "RELEASE_APPROVED".equals(e.getEventType()))).isTrue();

        // 4. Revoked requester institution membership prevents final approval -> 409
        mockMvc.perform(post("/api/fdrs/{id}/release-request", inst3)
                        .cookie(req2Cookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"req3\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/fdrs/{id}/release-review", inst3)
                        .cookie(revCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "reviewed3"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/fdrs/{id}/release-evidence", inst3)
                        .cookie(bankCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "evidenceType", "BANK_RELEASE_CONFIRMATION",
                                "payloadDigest", "digest-neg-3"
                        ))))
                .andExpect(status().isCreated());

        UserInstitutionEntity membership = userInstitutionRepo
                .findByUserIdAndStatusAndRevokedAtIsNull(req2.getId(), "ACTIVE").stream()
                .filter(ui -> ui.getInstitutionId().equals(inst.getId()))
                .findFirst().orElseThrow();
        membership.setStatus("REVOKED");
        membership.setRevokedAt(Instant.now());
        userInstitutionRepo.save(membership);

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", inst3)
                        .cookie(appCookie)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "revoked-membership"))))
                .andExpect(status().isConflict());
        assertThat(instrumentRepo.findById(inst3).orElseThrow().getLifecycleState())
                .isEqualTo(LifecycleState.RELEASE_REQUESTED);
        assertThat(ledgerRepo.findAll().stream()
                .noneMatch(e -> inst3.equals(e.getInstrumentId()) && "RELEASE_APPROVED".equals(e.getEventType()))).isTrue();
    }
}
