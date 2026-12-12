package com.fdrledger.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "fdr")
public record AppProperties(
        AuthProperties auth,
        CorsProperties cors,
        ExtractorProperties extractor,
        AttestationProperties attestation,
        LifecycleProperties lifecycle,
        UploadProperties upload
) {
    public record AuthProperties(
            boolean demoEnabled,
            long maxSessionLifetimeSeconds,
            int maxFailedLoginAttempts,
            int lockoutMinutes,
            String mfaEncryptionKeyB64,
            String mfaEncryptionKeyVersion,
            boolean bootstrapEnabled
    ) {}
    public record CorsProperties(List<String> allowedOrigins) {}
    public record ExtractorProperties(String baseUrl, int timeoutMs, double confidenceThreshold) {}
    public record AttestationProperties(String hmacSecret, long maxEvidenceSkewSeconds) {}
    public record LifecycleProperties(int expiringSoonDays) {}
    public record UploadProperties(String storageDir, long maxBytes) {}
}
