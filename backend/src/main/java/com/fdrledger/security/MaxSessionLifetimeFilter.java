package com.fdrledger.security;

import com.fdrledger.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

/**
 * Enforces the 8-hour absolute maximum session lifetime independently of idle timeout.
 */
@Component
public class MaxSessionLifetimeFilter extends OncePerRequestFilter {

    private final AppProperties properties;
    private final SecurityAuditService auditService;

    public MaxSessionLifetimeFilter(AppProperties properties, SecurityAuditService auditService) {
        this.properties = properties;
        this.auditService = auditService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            long maxSeconds = properties.auth().maxSessionLifetimeSeconds();
            if (maxSeconds > 0) {
                long ageMillis = Instant.now().toEpochMilli() - session.getCreationTime();
                if (ageMillis > maxSeconds * 1000L) {
                    Object principal = SecurityContextHolder.getContext().getAuthentication() != null
                            ? SecurityContextHolder.getContext().getAuthentication().getPrincipal()
                            : null;
                    Long userId = (principal instanceof AuthenticatedPrincipal ap) ? ap.userId() : null;
                    String email = (principal instanceof AuthenticatedPrincipal ap) ? ap.email() : null;
                    session.invalidate();
                    SecurityContextHolder.clearContext();
                    auditService.recordAuthEvent(userId, email, "SESSION_MAX_LIFETIME_EXPIRED", request.getRemoteAddr());

                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    response.getWriter().write(
                            "{\"title\":\"Session Expired\",\"status\":401,\"detail\":\"Maximum session lifetime exceeded\"}"
                    );
                    return;
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
