// Configures stateless JWT cookie security, CORS, CSP/HSTS/Referrer/nosniff headers, DB maintenance shield, rate limits, and Admin HQ permissions.
package com.arabicquest.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    public static final String CSP_DIRECTIVES =
            "default-src 'self'; " +
            "script-src 'self' 'unsafe-inline' https://www.youtube.com https://s.ytimg.com https://accounts.google.com https://cdn.jsdelivr.net; " +
            "frame-src 'self' https://www.youtube.com https://www.youtube-nocookie.com https://accounts.google.com; " +
            "style-src 'self' 'unsafe-inline' https://accounts.google.com https://fonts.googleapis.com; " +
            "img-src 'self' data: https://i.ytimg.com https://*.ytimg.com https://*.ggpht.com https://*.googleusercontent.com; " +
            "font-src 'self' data: https://fonts.gstatic.com; " +
            "connect-src 'self' https://accounts.google.com https://oauth2.googleapis.com; " +
            "worker-src 'self'; " +
            "frame-ancestors 'self'; " +
            "base-uri 'self'; " +
            "form-action 'self'";

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final DatabaseMaintenanceFilter databaseMaintenanceFilter;
    private final SensitiveEndpointRateLimitFilter rateLimitFilter;
    private final Environment environment;
    private final String adminSecretPath;
    private final String allowedOriginsProp;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            DatabaseMaintenanceFilter databaseMaintenanceFilter,
            SensitiveEndpointRateLimitFilter rateLimitFilter,
            Environment environment,
            @Value("${ADMIN_SECRET_PATH}") String adminSecretPath,
            @Value("${ALLOWED_ORIGINS:https://turathtona.site,https://www.turathtona.site}") String allowedOriginsProp) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.databaseMaintenanceFilter = databaseMaintenanceFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.environment = environment;
        this.adminSecretPath = cleanSlug(adminSecretPath);
        this.allowedOriginsProp = allowedOriginsProp;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        List<String> origins = new ArrayList<>();
        for (String origin : allowedOriginsProp.split(",")) {
            String trimmed = origin.trim();
            if (!trimmed.isEmpty()) {
                origins.add(trimmed);
            }
        }
        if (isDevProfile()) {
            origins.add("http://localhost:8080");
            origins.add("http://127.0.0.1:8080");
        }

        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "Accept", "X-Requested-With"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public AuthenticationEntryPoint customAuthenticationEntryPoint() {
        return (request, response, authException) -> {
            String corr = GlobalExceptionHandler.newCorrelationId();
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader("X-Correlation-Id", corr);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), Map.of(
                    "error", "Unauthorized",
                    "message", "Authentication required",
                    "correlationId", corr,
                    "status", 401
            ));
        };
    }

    @Bean
    public AccessDeniedHandler customAccessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            String corr = GlobalExceptionHandler.newCorrelationId();
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setHeader("X-Correlation-Id", corr);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), Map.of(
                    "error", "Forbidden",
                    "message", "Insufficient privileges",
                    "correlationId", corr,
                    "status", 403
            ));
        };
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        String hqBase = "/" + adminSecretPath;
        String hqLogin = "/" + adminSecretPath + "-login";
        String hqJs = "/" + adminSecretPath + ".js";

        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(headers -> headers
                .frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin)
                .contentTypeOptions(Customizer.withDefaults())
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000)
                    .requestMatcher(AnyRequestMatcher.INSTANCE))
                .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .contentSecurityPolicy(csp -> csp.policyDirectives(CSP_DIRECTIVES))
            )
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(customAuthenticationEntryPoint())
                .accessDeniedHandler(customAccessDeniedHandler())
            )
            .authorizeHttpRequests(auth -> {
                if (environment.getProperty("LIBRARY_PUBLIC_MODE", Boolean.class, false)) {
                    auth.requestMatchers(org.springframework.http.HttpMethod.GET,
                            "/library/**", "/api/library/books", "/api/library/books/**").permitAll();
                }
                auth.requestMatchers(
                    "/",
                    "/index.html",
                    "/maintenance.html",
                    "/maintenance-check.js",
                    "/offline.html",
                    "/sw.js",
                    "/login",
                    "/login/",
                    "/login.html",
                    "/change-password",
                    "/change-password/",
                    "/change-password.html",
                    "/student",
                    "/student/",
                    "/beta",
                    "/beta/",
                    "/style.css",
                    "/student-captions.css",
                    "/loading-ui.js", "/loading-ui.css",
                    "/data/playback-api.js",
                    "/mobile.css",
                    "/app.js",
                    "/student-captions.js",
                    "/components/player-fullscreen.js", "/pages/external-watch.js", "/data/unlock-api.js",
                    "/student-wallet.js",
                    "/quiz-empty-state.js",
                    "/mobile-episode-list.js",
                    "/mobile-watch.js",
                    "/watch-tracker.js",
                    "/watch-resilience.js",
                    "/post-quiz-sync.js",
                    "/student-push.js",
                    "/student-journey.js",
                    "/library/components/library-navigation.js",
                    "/library/components/library-navigation.css",
                    "/student-learning-extras.js",
                    "/student-pwa-install.js",
                    "/student-completion-modes.js",
                    "/student-playback-position.js",
                    "/teen-ux.css",
                    "/teen-ux.js",
                    "/motion.css",
                    "/motion.js",
                    "/admin-mobile.css",
                    "/favicon.ico",
                    "/favicon-16x16.png",
                    "/favicon-32x32.png",
                    "/apple-touch-icon.png",
                    "/icon-192.png",
                    "/icon-512.png",
                    "/site.webmanifest",
                    "/images/**",
                    "/fonts/**",
                    "/design/**",
                    hqBase,
                    hqBase + "/",
                    hqLogin,
                    hqLogin + "/",
                    hqJs,
                    hqBase + "/admin-mobile.css",
                    hqBase + "/modules/**",
                    "/turath-hq",
                    "/turath-hq/",
                    "/turath-hq-login",
                    "/turath-hq-login/",
                    "/actuator/health",
                    "/api/public/**",
                    "/api/auth/login",
                    "/api/auth/google",
                    "/api/auth/logout"
                ).permitAll();

                if (isDevProfile()) {
                    auth.requestMatchers("/h2-console/**").permitAll();
                }

                auth.requestMatchers("/api/admin/**").hasRole("ADMIN")
                    .requestMatchers("/api/student/**").hasAnyRole("STUDENT", "ADMIN")
                    .requestMatchers("/api/beta/**").hasRole("ADMIN")
                    .requestMatchers("/api/auth/me", "/api/auth/change-password", "/api/auth/update-credentials").authenticated()
                    .anyRequest().authenticated();
            })
            .addFilterBefore(databaseMaintenanceFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(jwtAuthenticationFilter, DatabaseMaintenanceFilter.class)
            .addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class);

        return http.build();
    }

    private boolean isDevProfile() {
        List<String> profiles = Arrays.asList(environment.getActiveProfiles());
        return profiles.isEmpty() || profiles.contains("dev");
    }

    private static String cleanSlug(String raw) {
        String normalized = ProdStartupValidator.normalizeSlug(raw);
        if (normalized == null) {
            throw new IllegalStateException("ADMIN_SECRET_PATH must be configured and non-blank");
        }
        return normalized;
    }
}
