// Sliding-window rate limiter protecting /api/auth/* and sensitive /api/admin/* mutation/export endpoints.
package com.arabicquest.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

@Component
public class SensitiveEndpointRateLimitFilter extends OncePerRequestFilter {

    private static final int AUTH_MAX_PER_MINUTE = 25;
    private static final int SENSITIVE_ADMIN_MAX_PER_MINUTE = 30;
    private static final long WINDOW_SECONDS = 60L;

    private final Map<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public void resetBuckets() {
        buckets.clear();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        String method = request.getMethod();
        Integer limit = resolveLimitPerMinute(method, uri);
        if (limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = (auth != null && auth.isAuthenticated()) ? auth.getName() : "anon";
        String ip = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
        String bucketKey = bucketCategory(uri) + ":" + ip + ":" + actor;

        if (!tryAcquire(bucketKey, limit)) {
            String corr = GlobalExceptionHandler.newCorrelationId();
            response.setStatus(429);
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(WINDOW_SECONDS));
            response.setHeader("X-Correlation-Id", corr);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("error", "Too many requests. Please wait a minute and try again.");
            body.put("message", "Too many requests. Please wait a minute and try again.");
            body.put("retryAfterSeconds", WINDOW_SECONDS);
            body.put("correlationId", corr);
            body.put("status", 429);
            objectMapper.writeValue(response.getWriter(), body);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private Integer resolveLimitPerMinute(String method, String uri) {
        if (uri == null || method == null) return null;
        if ("POST".equalsIgnoreCase(method) && (
                uri.equals("/api/auth/login")
                || uri.equals("/api/auth/google")
                || uri.equals("/api/auth/change-password")
                || uri.equals("/api/auth/update-credentials"))) {
            return AUTH_MAX_PER_MINUTE;
        }
        if (uri.startsWith("/api/admin/backups/export")) {
            return SENSITIVE_ADMIN_MAX_PER_MINUTE;
        }
        if ("POST".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method)) {
            if (uri.contains("/password-reset")
                    || uri.contains("/reset-password")
                    || uri.startsWith("/api/admin/payouts")
                    || uri.contains("/adjustments")
                    || (uri.startsWith("/api/admin/students/") && "DELETE".equalsIgnoreCase(method))
                    || uri.equals("/api/admin/notifications/test")) {
                return SENSITIVE_ADMIN_MAX_PER_MINUTE;
            }
        }
        return null;
    }

    private static String bucketCategory(String uri) {
        if (uri.startsWith("/api/auth/")) return "auth";
        if (uri.startsWith("/api/admin/backups/")) return "admin-backup";
        return "admin-sensitive";
    }

    private boolean tryAcquire(String key, int maxPerMinute) {
        Instant now = Instant.now();
        Deque<Instant> q = buckets.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(now.minusSeconds(WINDOW_SECONDS))) {
                q.pollFirst();
            }
            if (q.size() >= maxPerMinute) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }
}
