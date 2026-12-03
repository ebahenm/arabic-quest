// Logs DEBUG response payload byte sizes, slow requests, and aggregates top endpoint payload metrics for System Health.
package com.arabicquest.config;

import com.arabicquest.service.DiagnosticsTrackerService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;

@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class ResponsePayloadSizeLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ResponsePayloadSizeLoggingFilter.class);

    private final DiagnosticsTrackerService diagnosticsTracker;
    private final long slowThresholdMs;

    public ResponsePayloadSizeLoggingFilter(
            DiagnosticsTrackerService diagnosticsTracker,
            @Value("${SLOW_QUERY_THRESHOLD_MS:250}") long slowThresholdMs) {
        this.diagnosticsTracker = diagnosticsTracker;
        this.slowThresholdMs = slowThresholdMs;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || (!uri.startsWith("/api/student/") && !uri.startsWith("/api/admin/"));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        ContentCachingResponseWrapper wrapped = new ContentCachingResponseWrapper(response);
        long startNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, wrapped);
        } finally {
            int bytes = wrapped.getContentSize();
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (diagnosticsTracker != null) {
                diagnosticsTracker.recordPayloadSize(request.getMethod(), request.getRequestURI(), bytes, durationMs);
            }
            if (log.isDebugEnabled()) {
                log.debug("API_PAYLOAD method={} path={} status={} bytes={} durationMs={}",
                        request.getMethod(), request.getRequestURI(), wrapped.getStatus(), bytes, durationMs);
                if (durationMs >= slowThresholdMs) {
                    log.debug("SLOW_ENDPOINT method={} path={} durationMs={} bytes={}",
                            request.getMethod(), request.getRequestURI(), durationMs, bytes);
                }
            }
            wrapped.copyBodyToResponse();
        }
    }
}
