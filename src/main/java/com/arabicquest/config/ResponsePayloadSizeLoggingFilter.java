// Logs response payload byte sizes at DEBUG level for student and admin API endpoints to monitor DB/network transfer.
package com.arabicquest.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!log.isDebugEnabled()) {
            return true;
        }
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
            log.debug("API_PAYLOAD method={} path={} status={} bytes={} durationMs={}",
                    request.getMethod(), request.getRequestURI(), wrapped.getStatus(), bytes, durationMs);
            wrapped.copyBodyToResponse();
        }
    }
}
