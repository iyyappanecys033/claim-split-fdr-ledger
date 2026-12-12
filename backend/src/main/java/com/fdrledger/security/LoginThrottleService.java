package com.fdrledger.security;

import com.fdrledger.config.AppProperties;
import com.fdrledger.persistence.entity.UserEntity;
import com.fdrledger.persistence.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * IP-level sliding-window rate limiter and persisted per-account temporary lockout.
 */
@Service
public class LoginThrottleService {

    private static final int MAX_ATTEMPTS_PER_IP_WINDOW = 20;
    private static final long IP_WINDOW_MILLIS = 60_000L;
    private static final int MAX_TRACKED_IPS = 10_000;

    private final UserRepository userRepository;
    private final SecurityAuditService auditService;
    private final AppProperties properties;
    private final ConcurrentHashMap<String, Deque<Long>> ipAttempts = new ConcurrentHashMap<>();

    public LoginThrottleService(
            UserRepository userRepository,
            SecurityAuditService auditService,
            AppProperties properties
    ) {
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.properties = properties;
    }

    public boolean isIpRateLimited(String ipAddress) {
        String key = (ipAddress != null && !ipAddress.isBlank()) ? ipAddress.strip() : "unknown";
        long now = System.currentTimeMillis();
        if (ipAttempts.size() >= MAX_TRACKED_IPS && !ipAttempts.containsKey(key)) {
            ipAttempts.entrySet().removeIf(e -> {
                Deque<Long> q = e.getValue();
                synchronized (q) {
                    while (!q.isEmpty() && now - q.peekFirst() > IP_WINDOW_MILLIS) {
                        q.pollFirst();
                    }
                    return q.isEmpty();
                }
            });
            if (ipAttempts.size() >= MAX_TRACKED_IPS) {
                ipAttempts.clear();
            }
        }
        Deque<Long> timestamps = ipAttempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > IP_WINDOW_MILLIS) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_ATTEMPTS_PER_IP_WINDOW) {
                return true;
            }
            timestamps.addLast(now);
            return false;
        }
    }

    public boolean isAccountLocked(UserEntity user, Instant now) {
        return user.getLockedUntil() != null && user.getLockedUntil().isAfter(now);
    }

    @Transactional
    public void recordFailure(UserEntity user, String ipAddress) {
        int maxAttempts = properties.auth().maxFailedLoginAttempts();
        int lockoutMinutes = properties.auth().lockoutMinutes();

        int next = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(next);
        if (next >= maxAttempts) {
            user.setLockedUntil(Instant.now().plus(lockoutMinutes, ChronoUnit.MINUTES));
            auditService.recordSecurityEventInNewTx(
                    user.getId(),
                    "ACCOUNT_LOCKED",
                    "WARN",
                    "USER",
                    String.valueOf(user.getId()),
                    java.util.Map.of("lockoutMinutes", lockoutMinutes)
            );
        }
        userRepository.save(user);
        auditService.recordAuthEvent(user.getId(), user.getEmail(), "LOGIN_FAILED", ipAddress);
    }

    @Transactional
    public void resetFailures(UserEntity user) {
        if (user.getFailedLoginAttempts() > 0 || user.getLockedUntil() != null) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        }
    }
}
