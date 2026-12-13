package com.fdrledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fdrledger.api.dto.ApiDtos.*;
import com.fdrledger.domain.model.*;
import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.persistence.repository.DeadlineAlertRepository;
import com.fdrledger.persistence.repository.DecisionLedgerRepository;
import com.fdrledger.service.DeadlineAlertScheduler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FdrLedgerIntegrationTest {

    private static final String TEST_SECRET = "test-attestation-hmac-secret";
    private static HttpServer stubExtractorServer;
    private static int stubExtractorPort;

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CanonicalJsonService canonicalJsonService;
    @Autowired DecisionLedgerRepository ledgerRepository;
    @Autowired DeadlineAlertRepository alertRepository;
    @Autowired DeadlineAlertScheduler deadlineAlertScheduler;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeAll
    static void startStubExtractor() throws Exception {
        stubExtractorServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stubExtractorServer.createContext("/extract", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            String reqText = new String(body, StandardCharsets.ISO_8859_1);
            // Return poisoned inflated amount and low-confidence fields
            String json = """
                    {
                      "instrument_id": 1,
                      "fdr_ref_no": {"value": "FDR-POISON", "confidence": 0.96},
                      "bank_code": {"value": "ICIC", "confidence": 0.91},
                      "amount_paise": {"value": 999999999, "confidence": 0.60},
                      "issue_date": {"value": "2026-01-01", "confidence": 0.90},
                      "maturity_date": {"value": "2035-01-01", "confidence": 0.72}
                    }
                    """;
            if (reqText.contains("FAIL_EXTRACTOR")) {
                exchange.sendResponseHeaders(500, 0);
                exchange.close();
                return;
            }
            byte[] respBytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, respBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(respBytes);
            }
        });
        stubExtractorServer.start();
        stubExtractorPort = stubExtractorServer.getAddress().getPort();
    }

    @AfterAll
    static void stopStubExtractor() {
        if (stubExtractorServer != null) {
            stubExtractorServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void overrideExtractorUrl(DynamicPropertyRegistry registry) {
        registry.add("fdr.extractor.base-url", () -> "http://127.0.0.1:" + stubExtractorPort);
    }

    private Long registerInstrument(String institutionId, String refNo) throws Exception {
        CreateInstrumentRequest req = new CreateInstrumentRequest(institutionId, refNo);
        MvcResult res = mockMvc.perform(post("/api/fdrs")
                        .header("X-Demo-Role", "INSTITUTION_USER")
                        .header("X-Actor-Id", "inst-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lifecycleState").value("UNATTESTED"))
                .andReturn();
        return objectMapper.readValue(res.getResponse().getContentAsString(), InstrumentSummaryResponse.class).id();
    }

    private String sign(AttestationRequest req) {
        return canonicalJsonService.hmacSha256Hex(TEST_SECRET, canonicalJsonService.toCanonicalJson(req));
    }

    @Test
    void claimEditAfterAttestationPreservesAttestedStateRaisesMismatchAndBlocksRelease() throws Exception {
        Long id = registerInstrument("INST-A", "FDR-101");
        LocalDate maturity = LocalDate.now().plusDays(90);

        SubmitClaimRequest initialClaim = new SubmitClaimRequest("FDR-101", "HDFC", 500_000L, LocalDate.now().minusDays(10), maturity);
        mockMvc.perform(post("/api/fdrs/{id}/claims", id)
                        .header("X-Demo-Role", "INSTITUTION_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(initialClaim)))
                .andExpect(status().isCreated());

        AttestationRequest att = new AttestationRequest(
                id, Instant.parse("2026-12-01T10:00:00Z"), "HDFC", 500_000L,
                LocalDate.now().minusDays(10), maturity, AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", sign(att))
                        .header("Idempotency-Key", "idem-101-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("ACTIVE"))
                .andExpect(jsonPath("$.discrepancies").isEmpty());

        SubmitClaimRequest editedClaim = new SubmitClaimRequest("FDR-101", "HDFC", 999_999L, LocalDate.now().minusDays(10), maturity);
        mockMvc.perform(post("/api/fdrs/{id}/claims", id)
                        .header("X-Demo-Role", "INSTITUTION_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(editedClaim)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.claimVersion").value(2));

        mockMvc.perform(get("/api/fdrs/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("ACTIVE"))
                .andExpect(jsonPath("$.latestAttestation.amountPaise").value(500_000L))
                .andExpect(jsonPath("$.openDiscrepancies[0].code").value("AMOUNT_MISMATCH"));

        mockMvc.perform(post("/api/fdrs/{id}/release-request", id)
                        .header("X-Demo-Role", "INSTITUTION_USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("RELEASE_REQUESTED"));

        long ledgerBeforeBlock = ledgerRepository.count();

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", id)
                        .header("X-Demo-Role", "REGULATOR_APPROVER")
                        .header("X-Actor-Id", "reg-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "try approve"))))
                .andExpect(status().isConflict());

        // Verify RELEASE_BLOCKED was committed after TX1 rollback without MySQL InnoDB lock-wait deadlock,
        // and that the SHA-256 hash chain remains intact.
        assertThat(ledgerRepository.count()).isEqualTo(ledgerBeforeBlock + 1);
        assertThat(ledgerRepository.findTopByOrderByIdDesc().orElseThrow().getEventType()).isEqualTo("RELEASE_BLOCKED");

        mockMvc.perform(get("/api/ledger/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));
    }

    @Test
    void poisonedHttpExtractorResponseUpdatesDraftOnlyAndSurfacesNeedsReview() throws Exception {
        Long id = registerInstrument("INST-B", "FDR-202");
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "poisoned.pdf",
                "application/pdf",
                "%PDF-1.4\nFDR_REF: FDR-202".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/fdrs/{id}/document", id)
                        .file(pdfFile)
                        .header("X-Demo-Role", "INSTITUTION_USER"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.extractionStatus").value("DRAFT_PENDING"));

        // Poll until async HTTP extraction completes
        String statusVal = "DRAFT_PENDING";
        for (int i = 0; i < 30; i++) {
            MvcResult res = mockMvc.perform(get("/api/fdrs/{id}", id)).andReturn();
            InstrumentDetailResponse detail = objectMapper.readValue(
                    res.getResponse().getContentAsString(), InstrumentDetailResponse.class
            );
            statusVal = detail.extractionStatus().name();
            if ("EXTRACTED".equals(statusVal)) {
                break;
            }
            Thread.sleep(50);
        }
        assertThat(statusVal).isEqualTo("EXTRACTED");

        mockMvc.perform(get("/api/fdrs/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("UNATTESTED"))
                .andExpect(jsonPath("$.latestClaim.source").value("EXTRACTOR"))
                .andExpect(jsonPath("$.latestClaim.amountPaise").value(999999999))
                .andExpect(jsonPath("$.latestClaim.needsReview").value(true))
                .andExpect(jsonPath("$.latestClaim.confidenceJson", containsString("NEEDS_REVIEW")))
                .andExpect(jsonPath("$.latestAttestation").doesNotExist());
    }

    @Test
    void institutionUserAndAuditorCannotCallReleaseDecisionOrMutateClaimsAsAuditor() throws Exception {
        Long id = registerInstrument("INST-RBAC", "FDR-RBAC-1");

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", id)
                        .header("X-Demo-Role", "INSTITUTION_USER")
                        .header("X-Actor-Id", "inst-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "self-approve"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/fdrs/{id}/release-decision", id)
                        .header("X-Demo-Role", "AUDITOR")
                        .header("X-Actor-Id", "auditor-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReleaseDecisionRequest(ReleaseDecisionType.APPROVED, "auditor-approve"))))
                .andExpect(status().isForbidden());

        SubmitClaimRequest auditorClaim = new SubmitClaimRequest(
                "FDR-RBAC-1", "HDFC", 500_000L, LocalDate.now().minusDays(1), LocalDate.now().plusDays(30)
        );
        mockMvc.perform(post("/api/fdrs/{id}/claims", id)
                        .header("X-Demo-Role", "AUDITOR")
                        .header("X-Actor-Id", "auditor-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(auditorClaim)))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateIdempotencyKeyIsNoOpAndStaleAsOfTsReturns409AndBadHmacReturns401() throws Exception {
        Long id = registerInstrument("INST-C", "FDR-303");
        LocalDate maturity = LocalDate.now().plusDays(120);

        AttestationRequest att = new AttestationRequest(
                id, Instant.parse("2026-12-05T10:00:00Z"), "SBI", 250_000L,
                LocalDate.now().minusDays(5), maturity, AttestedStatus.ACTIVE
        );

        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", "0000deadbeef")
                        .header("Idempotency-Key", "idem-303-bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isUnauthorized());

        long ledgerCountBefore = ledgerRepository.count();

        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", sign(att))
                        .header("Idempotency-Key", "idem-303-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        long ledgerCountAfterFirst = ledgerRepository.count();
        assertThat(ledgerCountAfterFirst).isEqualTo(ledgerCountBefore + 1);

        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", sign(att))
                        .header("Idempotency-Key", "idem-303-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        assertThat(ledgerRepository.count()).isEqualTo(ledgerCountAfterFirst);

        AttestationRequest stale = new AttestationRequest(
                id, Instant.parse("2026-12-04T10:00:00Z"), "SBI", 250_000L,
                LocalDate.now().minusDays(5), maturity, AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", sign(stale))
                        .header("Idempotency-Key", "idem-303-stale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(stale)))
                .andExpect(status().isConflict());

        assertThat(ledgerRepository.count()).isEqualTo(ledgerCountAfterFirst + 1);
    }

    @Test
    @DirtiesContext
    void concurrentAttestationsProduceZeroLostUpdatesAndSingleUnbrokenHashChain() throws Exception {
        int workers = 6;
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < workers; i++) {
            ids.add(registerInstrument("INST-CONC", "FDR-CONC-" + i));
        }

        long initialLedgerCount = ledgerRepository.count();
        LocalDate maturity = LocalDate.now().plusDays(180);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < workers; i++) {
            final Long instId = ids.get(i);
            final String idemKey = "idem-conc-" + i;
            futures.add(pool.submit(() -> {
                AttestationRequest att = new AttestationRequest(
                        instId, Instant.parse("2026-12-10T10:00:00Z"), "HDFC", 750_000L,
                        LocalDate.now().minusDays(1), maturity, AttestedStatus.ACTIVE
                );
                String body = objectMapper.writeValueAsString(att);
                String sig = sign(att);
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/attestations")
                                .header("X-Attestation-Signature", sig)
                                .header("Idempotency-Key", idemKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        for (Future<Integer> future : futures) {
            assertThat(future.get(15, TimeUnit.SECONDS)).isEqualTo(200);
        }
        pool.shutdown();

        assertThat(ledgerRepository.count()).isEqualTo(initialLedgerCount + workers);

        mockMvc.perform(get("/api/ledger/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.checkedCount").value(initialLedgerCount + workers))
                .andExpect(jsonPath("$.firstBrokenId").doesNotExist());
    }

    @Test
    @DirtiesContext
    void ledgerVerifyDetectsDirectSqlTamperingWithExactFirstBrokenId() throws Exception {
        Long id = registerInstrument("INST-D", "FDR-404");
        LocalDate maturity = LocalDate.now().plusDays(10);

        SubmitClaimRequest claim = new SubmitClaimRequest("FDR-404", "AXIS", 100_000L, LocalDate.now().minusDays(20), maturity);
        mockMvc.perform(post("/api/fdrs/{id}/claims", id)
                        .header("X-Demo-Role", "INSTITUTION_USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(claim)))
                .andExpect(status().isCreated());

        AttestationRequest att = new AttestationRequest(
                id, Instant.parse("2026-12-06T10:00:00Z"), "AXIS", 100_000L,
                LocalDate.now().minusDays(20), maturity, AttestedStatus.ACTIVE
        );
        mockMvc.perform(post("/api/attestations")
                        .header("X-Attestation-Signature", sign(att))
                        .header("Idempotency-Key", "idem-404-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(att)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("EXPIRING_SOON"));

        deadlineAlertScheduler.evaluateDeadlines();
        long alertsAfterFirst = alertRepository.count();
        deadlineAlertScheduler.evaluateDeadlines();
        assertThat(alertRepository.count()).isEqualTo(alertsAfterFirst);

        mockMvc.perform(get("/api/ledger/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));

        Long targetId = ledgerRepository.findTopByOrderByIdDesc().orElseThrow().getId();
        jdbcTemplate.update("UPDATE decision_ledger SET payload_json = ? WHERE id = ?", "{\"tampered\":true}", targetId);

        mockMvc.perform(get("/api/ledger/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.firstBrokenId").value(targetId));
    }
}
