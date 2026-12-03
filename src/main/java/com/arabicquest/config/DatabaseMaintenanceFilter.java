// Serves friendly 503 HTML or JSON when the database is unreachable and auto-recovers as soon as connectivity returns.
package com.arabicquest.config;

import com.arabicquest.service.DatabaseAvailabilityService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class DatabaseMaintenanceFilter extends OncePerRequestFilter {

    private final DatabaseAvailabilityService availabilityService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile String cachedMaintenanceHtml;

    public DatabaseMaintenanceFilter(DatabaseAvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return true;
        if (uri.startsWith("/actuator")) return true;
        return isStaticAsset(uri);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (availabilityService.isAvailable()) {
            filterChain.doFilter(request, response);
            return;
        }
        writeUnavailableResponse(request, response);
    }

    public void writeUnavailableResponse(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String correlationId = "err-" + UUID.randomUUID().toString().substring(0, 8);
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader(HttpHeaders.RETRY_AFTER, "15");
        response.setHeader("X-Correlation-Id", correlationId);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        String uri = request.getRequestURI() != null ? request.getRequestURI() : "";
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        boolean wantsApiJson = uri.startsWith("/api/")
                || (accept != null && accept.contains("application/json") && !accept.contains("text/html"));

        if (wantsApiJson) {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("error", "We'll be back soon. Service is temporarily reconnecting.");
            payload.put("message", "We'll be back soon. Please try again in a moment.");
            payload.put("correlationId", correlationId);
            payload.put("status", 503);
            objectMapper.writeValue(response.getWriter(), payload);
        } else {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write(loadMaintenanceHtml());
        }
    }

    private String loadMaintenanceHtml() throws IOException {
        if (cachedMaintenanceHtml != null) {
            return cachedMaintenanceHtml;
        }
        ClassPathResource res = new ClassPathResource("static/maintenance.html");
        try (InputStream is = res.getInputStream()) {
            cachedMaintenanceHtml = StreamUtils.copyToString(is, StandardCharsets.UTF_8);
            return cachedMaintenanceHtml;
        }
    }

    private static boolean isStaticAsset(String uri) {
        return uri.endsWith(".css")
                || uri.endsWith(".js")
                || uri.endsWith(".png")
                || uri.endsWith(".ico")
                || uri.endsWith(".webmanifest")
                || uri.startsWith("/images/")
                || uri.startsWith("/fonts/");
    }
}
