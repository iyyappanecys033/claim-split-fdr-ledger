package com.fdrledger.security;

import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.persistence.entity.AuthenticationEventEntity;
import com.fdrledger.persistence.entity.SecurityEventEntity;
import com.fdrledger.persistence.repository.AuthenticationEventRepository;
import com.fdrledger.persistence.repository.SecurityEventRepository;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Persists authentication and security events without logging passwords, tokens, OTPs, or secrets.
 */
@Service
public class SecurityAuditService {

    private final AuthenticationEventRepository authEventRepo;
    private final SecurityEventRepository secEventRepo;
    private final CanonicalJsonService canonicalJsonService;

    public SecurityAuditService(
            AuthenticationEventRepository authEventRepo,
            SecurityEventRepository secEventRepo,
            CanonicalJsonService canonicalJsonService
    ) {
        this.authEventRepo = authEventRepo;
        this.secEventRepo = secEventRepo;
        this.canonicalJsonService = canonicalJsonService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAuthEvent(Long userId, String email, String eventType, String ipAddress) {
        AuthenticationEventEntity ev = new AuthenticationEventEntity();
        ev.setUserId(userId);
        ev.setEmail(sanitize(email, 255));
        ev.setEventType(sanitize(eventType, 64));
        ev.setIpAddress(sanitize(ipAddress, 64));
        ev.setCorrelationId(MDC.get("correlationId"));
        authEventRepo.save(ev);
    }

    @Transactional
    public void recordSecurityEvent(
            Long actorUserId,
            String eventType,
            String severity,
            String resourceType,
            String resourceId,
            Map<String, Object> safeDetails
    ) {
        saveSecurityEvent(actorUserId, eventType, severity, resourceType, resourceId, safeDetails);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSecurityEventInNewTx(
            Long actorUserId,
            String eventType,
            String severity,
            String resourceType,
            String resourceId,
            Map<String, Object> safeDetails
    ) {
        saveSecurityEvent(actorUserId, eventType, severity, resourceType, resourceId, safeDetails);
    }

    private void saveSecurityEvent(
            Long actorUserId,
            String eventType,
            String severity,
            String resourceType,
            String resourceId,
            Map<String, Object> safeDetails
    ) {
        SecurityEventEntity ev = new SecurityEventEntity();
        ev.setActorUserId(actorUserId);
        ev.setEventType(sanitize(eventType, 64));
        ev.setSeverity(sanitize(severity, 16));
        ev.setResourceType(sanitize(resourceType, 64));
        ev.setResourceId(sanitize(resourceId, 64));
        ev.setDetailJson(safeDetails != null ? canonicalJsonService.toCanonicalJson(safeDetails) : null);
        ev.setCorrelationId(MDC.get("correlationId"));
        secEventRepo.save(ev);
    }

    private static String sanitize(String value, int maxLen) {
        if (value == null) return null;
        String cleaned = value.replaceAll("[\\r\\n\\t]", " ").strip();
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }
}
