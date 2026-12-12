package com.fdrledger.security;

import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Revokes all active server-side Spring Sessions for a user principal on logout, disablement, or password reset.
 */
@Service
public class SessionRevocationService {

    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    public SessionRevocationService(FindByIndexNameSessionRepository<? extends Session> sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    public int revokeAllForUser(Long userId) {
        if (userId == null) {
            return 0;
        }
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(String.valueOf(userId));
        int count = 0;
        for (String sessionId : sessions.keySet()) {
            sessionRepository.deleteById(sessionId);
            count++;
        }
        return count;
    }
}
