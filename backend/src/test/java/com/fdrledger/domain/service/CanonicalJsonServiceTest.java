package com.fdrledger.domain.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CanonicalJsonServiceTest {

    private final CanonicalJsonService service = new CanonicalJsonService();

    @Test
    void canonicalJsonSortsKeysDeterministically() {
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("z", 1);
        first.put("a", "hello");

        Map<String, Object> second = new LinkedHashMap<>();
        second.put("a", "hello");
        second.put("z", 1);

        assertThat(service.toCanonicalJson(first)).isEqualTo("{\"a\":\"hello\",\"z\":1}");
        assertThat(service.toCanonicalJson(first)).isEqualTo(service.toCanonicalJson(second));
    }

    @Test
    void hmacVerifySucceedsAndRejectsTamperedPayloadOrSignature() {
        String secret = "test-secret";
        String payload = "{\"amountPaise\":100000,\"instrumentId\":1}";
        String sig = service.hmacSha256Hex(secret, payload);

        assertThat(service.verifyHmacSha256(secret, payload, sig)).isTrue();
        assertThat(service.verifyHmacSha256(secret, payload, "sha256=" + sig)).isTrue();
        assertThat(service.verifyHmacSha256(secret, payload + " ", sig)).isFalse();

        char flipped = sig.charAt(0) == 'a' ? 'b' : 'a';
        String tamperedSig = flipped + sig.substring(1);
        assertThat(service.verifyHmacSha256(secret, payload, tamperedSig)).isFalse();
    }

    @Test
    void ledgerHashIsDeterministic() {
        String hash1 = service.computeLedgerEntryHash(CanonicalJsonService.GENESIS_HASH, "{\"event\":\"A\"}");
        String hash2 = service.computeLedgerEntryHash(CanonicalJsonService.GENESIS_HASH, "{\"event\":\"A\"}");
        String hash3 = service.computeLedgerEntryHash(CanonicalJsonService.GENESIS_HASH, "{\"event\":\"B\"}");

        assertThat(hash1).hasSize(64).isEqualTo(hash2).isNotEqualTo(hash3);
    }
}
