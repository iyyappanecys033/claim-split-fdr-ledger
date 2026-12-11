package com.fdrledger.config;

import com.fdrledger.domain.model.Role;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Header-based demo role filter (X-Demo-Role, X-Actor-Id).
 * Demo-only: NOT production SSO/JWT. Disabled in prod unless DEMO_AUTH_ENABLED=true.
 */
@Component
public class RoleFilter extends OncePerRequestFilter {

    public static final String HEADER_ROLE = "X-Demo-Role";
    public static final String HEADER_ACTOR_ID = "X-Actor-Id";

    private final AppProperties properties;

    public RoleFilter(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path.startsWith("/actuator/") || path.equals("/api/attestations")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (properties.auth() == null || !properties.auth().demoEnabled()) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter().write(
                    "{\"title\":\"Authentication Required\",\"status\":401,"
                            + "\"detail\":\"Demo header auth is disabled in prod; configure JWT/SSO or set DEMO_AUTH_ENABLED=true\"}"
            );
            return;
        }

        String roleHeader = request.getHeader(HEADER_ROLE);
        String actorHeader = request.getHeader(HEADER_ACTOR_ID);

        Role role = Role.INSTITUTION_USER;
        if (roleHeader != null && !roleHeader.isBlank()) {
            try {
                role = Role.valueOf(roleHeader.strip().toUpperCase());
            } catch (IllegalArgumentException ex) {
                response.setStatus(HttpStatus.BAD_REQUEST.value());
                response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                response.getWriter().write(
                        "{\"title\":\"Invalid role header\",\"status\":400,\"detail\":\"Unknown X-Demo-Role: " + roleHeader + "\"}"
                );
                return;
            }
        }

        String actorId = (actorHeader != null && !actorHeader.isBlank()) ? actorHeader.strip() : "demo-actor";
        request.setAttribute(ActorContext.REQUEST_ATTR, new ActorContext(role, actorId));
        filterChain.doFilter(request, response);
    }
}
