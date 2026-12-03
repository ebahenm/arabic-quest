// Holds bounded in-memory ring buffers for sanitized server/client errors and per-endpoint payload size statistics.
package com.arabicquest.service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class DiagnosticsTrackerService {

    public static final int MAX_RECENT_EVENTS = 50;
    private static final int MAX_TRACKED_ENDPOINTS = 200;

    private final Instant startedAt = Instant.now();
    private final Deque<ServerErrorEntry> serverErrors = new ConcurrentLinkedDeque<>();
    private final Deque<ClientErrorEntry> clientErrors = new ConcurrentLinkedDeque<>();
    private final Map<String, PayloadStat> endpointPayloads = new ConcurrentHashMap<>();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    public record ServerErrorEntry(
            String correlationId,
            int status,
            String path,
            String message,
            String timestamp
    ) {}

    public record ClientErrorEntry(
            String browser,
            String message,
            String timestamp
    ) {}

    public record EndpointPayloadView(
            String endpoint,
            long hits,
            long maxBytes,
            long avgBytes,
            long maxDurationMs
    ) {}

    private static final class PayloadStat {
        final AtomicLong hits = new AtomicLong();
        final AtomicLong totalBytes = new AtomicLong();
        final AtomicLong maxBytes = new AtomicLong();
        final AtomicLong maxDurationMs = new AtomicLong();
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public long getUptimeSeconds() {
        return Math.max(0L, Instant.now().getEpochSecond() - startedAt.getEpochSecond());
    }

    public void recordServerError(String correlationId, int status, String path, String rawMessage) {
        String safePath = sanitizeShort(path, 120);
        String safeMsg = AiErrorSanitizer.sanitizeText(sanitizeShort(rawMessage, 240));
        serverErrors.addFirst(new ServerErrorEntry(
                correlationId != null ? correlationId : "err-unknown",
                status,
                safePath.isEmpty() ? "/" : safePath,
                safeMsg.isEmpty() ? "Unexpected server error" : safeMsg,
                Instant.now().toString()
        ));
        trimDeque(serverErrors);
        if (status >= 500 && eventPublisher != null) {
            try {
                eventPublisher.publishEvent(new NotificationDomainEvents.AdminTriggerEvent(
                        NotificationDomainEvents.SYSTEM_HEALTH_ALERT,
                        null, null, null, null,
                        "System health alert (HTTP " + status + " at " + (safePath.isEmpty() ? "/" : safePath) + "): " + safeMsg,
                        Map.of("status", status, "path", safePath, "correlationId", correlationId != null ? correlationId : "err"),
                        false));
            } catch (Exception ignored) {}
        }
    }

    public void recordClientError(String browser, String message) {
        clientErrors.addFirst(new ClientErrorEntry(
                browser == null || browser.isBlank() ? "unknown" : sanitizeShort(browser, 120),
                AiErrorSanitizer.sanitizeText(sanitizeShort(message, 260)),
                Instant.now().toString()
        ));
        trimDeque(clientErrors);
    }

    public void recordPayloadSize(String method, String rawUri, int bytes, long durationMs) {
        if (rawUri == null || (!rawUri.startsWith("/api/student/") && !rawUri.startsWith("/api/admin/"))) {
            return;
        }
        String key = (method != null ? method.toUpperCase(Locale.ROOT) : "GET") + " " + normalizeEndpointPath(rawUri);
        if (endpointPayloads.size() >= MAX_TRACKED_ENDPOINTS && !endpointPayloads.containsKey(key)) {
            return;
        }
        PayloadStat stat = endpointPayloads.computeIfAbsent(key, k -> new PayloadStat());
        stat.hits.incrementAndGet();
        stat.totalBytes.addAndGet(Math.max(0, bytes));
        stat.maxBytes.accumulateAndGet(Math.max(0, bytes), Math::max);
        stat.maxDurationMs.accumulateAndGet(Math.max(0L, durationMs), Math::max);
    }

    public List<ServerErrorEntry> getRecentServerErrors() {
        return new ArrayList<>(serverErrors);
    }

    public List<ClientErrorEntry> getRecentClientErrors() {
        return new ArrayList<>(clientErrors);
    }

    public List<EndpointPayloadView> getTopEndpointsByPayload(int limit) {
        int cap = Math.max(1, Math.min(50, limit));
        return endpointPayloads.entrySet().stream()
                .map(e -> {
                    PayloadStat s = e.getValue();
                    long h = Math.max(1L, s.hits.get());
                    return new EndpointPayloadView(
                            e.getKey(),
                            s.hits.get(),
                            s.maxBytes.get(),
                            s.totalBytes.get() / h,
                            s.maxDurationMs.get()
                    );
                })
                .sorted(Comparator.comparingLong(EndpointPayloadView::maxBytes).reversed())
                .limit(cap)
                .toList();
    }

    public static String normalizeEndpointPath(String uri) {
        return uri.replaceAll("/\\d+(?=/|$)", "/{id}");
    }

    private static <T> void trimDeque(Deque<T> deque) {
        while (deque.size() > MAX_RECENT_EVENTS) {
            deque.pollLast();
        }
    }

    private static String sanitizeShort(String s, int maxLen) {
        if (s == null) return "";
        String clean = s.replaceAll("[\\r\\n\\t\\x00-\\x1F]", " ").replaceAll("\\s+", " ").trim();
        return clean.length() > maxLen ? clean.substring(0, maxLen) : clean;
    }
}
