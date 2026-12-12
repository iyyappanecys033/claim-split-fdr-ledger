package com.fdrledger.config;

import com.fdrledger.security.MaxSessionLifetimeFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Spring Security configuration: Spring Session JDBC, CookieCsrfTokenRepository,
 * changeSessionId() fixation protection, method security, and strict PRE_MFA_SETUP restriction.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final AppProperties properties;
    private final RoleFilter roleFilter;
    private final MaxSessionLifetimeFilter maxSessionLifetimeFilter;

    public SecurityConfig(
            AppProperties properties,
            RoleFilter roleFilter,
            MaxSessionLifetimeFilter maxSessionLifetimeFilter
    ) {
        this.properties = properties;
        this.roleFilter = roleFilter;
        this.maxSessionLifetimeFilter = maxSessionLifetimeFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        boolean demoEnabled = properties.auth() != null && properties.auth().demoEnabled();

        CookieCsrfTokenRepository csrfRepo = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepo.setCookiePath("/");

        http
                .csrf(csrf -> {
                    csrf.csrfTokenRepository(csrfRepo)
                            .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                            .ignoringRequestMatchers("/api/attestations", "/api/bank/release-evidence");
                    if (demoEnabled) {
                        csrf.ignoringRequestMatchers(req -> {
                            String uri = req.getRequestURI();
                            return !uri.startsWith("/api/auth/") && req.getHeader(RoleFilter.HEADER_ROLE) != null;
                        });
                    }
                })
                .sessionManagement(sm -> sm
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation().changeSessionId()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> writeProblem(res, HttpStatus.UNAUTHORIZED, "Authentication Required", "Valid session required"))
                        .accessDeniedHandler((req, res, e) -> writeProblem(res, HttpStatus.FORBIDDEN, "Forbidden", "Access denied"))
                )
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(
                            "/actuator/health",
                            "/api/auth/csrf",
                            "/api/auth/login",
                            "/api/auth/bootstrap/**",
                            "/api/auth/invitations/accept",
                            "/api/auth/password-reset/**",
                            "/api/attestations",
                            "/api/bank/release-evidence"
                    ).permitAll();

                    auth.requestMatchers(
                            "/api/auth/mfa/enroll",
                            "/api/auth/mfa/verify",
                            "/api/auth/logout",
                            "/api/auth/me"
                    ).hasAnyAuthority("ROLE_PRE_MFA_SETUP", "ROLE_ACTIVE_USER");

                    auth.requestMatchers("/api/auth/active-institution").hasAuthority("ROLE_ACTIVE_USER");

                    if (demoEnabled) {
                        auth.requestMatchers("/api/fdrs/**", "/api/ledger/**").permitAll();
                    }
                    auth.anyRequest().hasAuthority("ROLE_ACTIVE_USER");
                })
                .addFilterBefore(maxSessionLifetimeFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(roleFilter, UsernamePasswordAuthenticationFilter.class)
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable());

        return http.build();
    }

    private static void writeProblem(HttpServletResponse res, HttpStatus status, String title, String detail)
            throws java.io.IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        res.getWriter().write(
                "{\"title\":\"" + title + "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\"}"
        );
    }
}
