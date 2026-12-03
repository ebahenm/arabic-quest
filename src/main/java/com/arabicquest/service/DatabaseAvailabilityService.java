// Tracks live database reachability with bounded non-blocking probes and automatic recovery callbacks.
package com.arabicquest.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class DatabaseAvailabilityService {

    private static final Logger log = LoggerFactory.getLogger(DatabaseAvailabilityService.class);
    private static final long REPROBE_INTERVAL_MS = 3_000L;

    private final DataSource dataSource;
    private final ExecutorService probeExecutor;
    private final AtomicBoolean available = new AtomicBoolean(true);
    private final AtomicBoolean simulatedOutage = new AtomicBoolean(false);
    private final AtomicLong lastProbeEpochMs = new AtomicLong(0L);
    private final AtomicLong lastLatencyMs = new AtomicLong(0L);
    private final AtomicReference<String> lastError = new AtomicReference<>("");
    private final AtomicReference<Instant> lastCheckedAt = new AtomicReference<>(Instant.now());
    private final List<Runnable> recoveryListeners = new CopyOnWriteArrayList<>();

    public DatabaseAvailabilityService(DataSource dataSource) {
        this.dataSource = dataSource;
        this.probeExecutor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "db-availability-probe");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    public void shutdown() {
        probeExecutor.shutdownNow();
    }

    public void onRecovered(Runnable listener) {
        if (listener != null) {
            recoveryListeners.add(listener);
        }
    }

    public void setSimulatedOutageForTest(boolean down) {
        simulatedOutage.set(down);
        if (down) {
            available.set(false);
            lastError.set("Simulated database outage");
        } else {
            probeNow(1_500L);
        }
    }

    public boolean isAvailable() {
        if (simulatedOutage.get()) {
            return false;
        }
        if (available.get()) {
            return true;
        }
        long now = System.currentTimeMillis();
        long prev = lastProbeEpochMs.get();
        if (now - prev >= REPROBE_INTERVAL_MS && lastProbeEpochMs.compareAndSet(prev, now)) {
            return probeNow(1_500L);
        }
        return available.get();
    }

    public boolean probeNow(long timeoutMs) {
        if (simulatedOutage.get()) {
            available.set(false);
            lastCheckedAt.set(Instant.now());
            return false;
        }
        lastProbeEpochMs.set(System.currentTimeMillis());
        long startNanos = System.nanoTime();
        Future<Boolean> future = probeExecutor.submit(this::executeSelectOne);
        try {
            boolean ok = Boolean.TRUE.equals(future.get(Math.max(250L, timeoutMs), TimeUnit.MILLISECONDS));
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            lastLatencyMs.set(elapsedMs);
            lastCheckedAt.set(Instant.now());
            if (ok) {
                boolean wasDown = !available.getAndSet(true);
                lastError.set("");
                if (wasDown) {
                    log.info("Database connectivity recovered ({} ms).", elapsedMs);
                    notifyRecoveryListeners();
                }
                return true;
            }
            available.set(false);
            return false;
        } catch (Exception ex) {
            future.cancel(true);
            markUnavailable(ex);
            return false;
        }
    }

    public void markUnavailable(Throwable ex) {
        boolean wasUp = available.getAndSet(false);
        lastCheckedAt.set(Instant.now());
        String clean = sanitizeDbError(ex);
        lastError.set(clean);
        if (wasUp) {
            log.warn("Database marked temporarily unavailable: {}", clean);
        }
    }

    public long getLastLatencyMs() {
        return lastLatencyMs.get();
    }

    public String getLastError() {
        return lastError.get();
    }

    public Instant getLastCheckedAt() {
        return lastCheckedAt.get();
    }

    private boolean executeSelectOne() {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT 1")) {
            ps.setQueryTimeout(2);
            ps.execute();
            return true;
        } catch (Exception ex) {
            lastError.set(sanitizeDbError(ex));
            return false;
        }
    }

    private void notifyRecoveryListeners() {
        for (Runnable r : recoveryListeners) {
            probeExecutor.submit(() -> {
                try {
                    r.run();
                } catch (Exception ex) {
                    log.warn("Database recovery callback error: {}", sanitizeDbError(ex));
                }
            });
        }
    }

    public static String sanitizeDbError(Throwable ex) {
        if (ex == null) return "Database unavailable";
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String raw = root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
        String redacted = AiErrorSanitizer.sanitizeText(raw);
        redacted = redacted.replaceAll("(?i)jdbc:[^\\s]+", "jdbc:[REDACTED]");
        redacted = redacted.replaceAll("(?i)postgres(?:ql)?://[^\\s]+", "postgresql://[REDACTED]");
        return redacted.length() > 200 ? redacted.substring(0, 200) : redacted;
    }
}
