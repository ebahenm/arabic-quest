// Coordinates non-destructive schema sync, admin seed, and legacy migrations immediately if DB is up or via background retries when DB is down.
package com.arabicquest.config;

import com.arabicquest.service.DatabaseAvailabilityService;
import com.arabicquest.service.GenerationJobService;
import com.arabicquest.service.TranscriptMigrationRunner;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@Order(100)
public class StartupBackgroundBootstrapService implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupBackgroundBootstrapService.class);

    private final DatabaseAvailabilityService availabilityService;
    private final JdbcTemplate jdbcTemplate;
    private final TranscriptMigrationRunner transcriptMigrationRunner;
    private final GenerationJobService generationJobService;
    private final List<Runnable> seedTasks = new CopyOnWriteArrayList<>();
    private final AtomicBoolean bootstrapCompleted = new AtomicBoolean(false);
    private final AtomicBoolean retryLoopScheduled = new AtomicBoolean(false);
    private final ScheduledExecutorService retryExecutor;

    public StartupBackgroundBootstrapService(
            DatabaseAvailabilityService availabilityService,
            JdbcTemplate jdbcTemplate,
            TranscriptMigrationRunner transcriptMigrationRunner,
            GenerationJobService generationJobService) {
        this.availabilityService = availabilityService;
        this.jdbcTemplate = jdbcTemplate;
        this.transcriptMigrationRunner = transcriptMigrationRunner;
        this.generationJobService = generationJobService;
        this.retryExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "startup-db-bootstrap-retry");
            t.setDaemon(true);
            return t;
        });
        this.availabilityService.onRecovered(this::tryBootstrapOnce);
    }

    @PreDestroy
    public void shutdown() {
        retryExecutor.shutdownNow();
    }

    public void registerSeedTask(Runnable task) {
        if (task != null) {
            seedTasks.add(task);
            if (bootstrapCompleted.get() && availabilityService.isAvailable()) {
                try {
                    task.run();
                } catch (Exception ex) {
                    bootstrapCompleted.set(false);
                    scheduleBackgroundRetry(1);
                }
            }
        }
    }

    public boolean isBootstrapCompleted() {
        return bootstrapCompleted.get();
    }

    @Override
    public void run(String... args) {
        if (availabilityService.probeNow(2_000L)) {
            tryBootstrapOnce();
        } else {
            log.warn("Database unreachable at startup; deferring schema sync, seeds, and migrations to background retry worker.");
            scheduleBackgroundRetry(1);
        }
    }

    public synchronized boolean tryBootstrapOnce() {
        if (bootstrapCompleted.get()) {
            return true;
        }
        if (!availabilityService.isAvailable() && !availabilityService.probeNow(1_500L)) {
            scheduleBackgroundRetry(1);
            return false;
        }
        try {
            applyNonDestructiveSchemaPatches();
            for (Runnable task : seedTasks) {
                task.run();
            }
            transcriptMigrationRunner.migrateLegacyEpisodeTranscripts();
            generationJobService.recoverStaleRunningJobs();
            bootstrapCompleted.set(true);
            log.info("Startup database bootstrap (schema sync, seeds, migrations, job recovery) completed cleanly.");
            return true;
        } catch (Exception ex) {
            availabilityService.markUnavailable(ex);
            log.warn("Startup bootstrap deferred due to database error ({}); scheduling background retry.",
                    DatabaseAvailabilityService.sanitizeDbError(ex));
            scheduleBackgroundRetry(1);
            return false;
        }
    }

    private void applyNonDestructiveSchemaPatches() {
        executePatchQuietly("ALTER TABLE episodes ADD COLUMN IF NOT EXISTS vocabulary_json TEXT");
    }

    public void executePatchQuietly(String ddl) {
        try {
            jdbcTemplate.execute(ddl);
        } catch (Exception ex) {
            log.debug("Non-destructive DDL patch skipped ({}): {}", ddl, ex.getMessage());
        }
    }

    private void scheduleBackgroundRetry(int attempt) {
        if (bootstrapCompleted.get()) return;
        if (!retryLoopScheduled.compareAndSet(false, true)) return;
        long delaySec = attempt <= 2 ? 5L : (attempt <= 5 ? 15L : 30L);
        retryExecutor.schedule(() -> {
            retryLoopScheduled.set(false);
            if (bootstrapCompleted.get()) return;
            if (availabilityService.probeNow(2_000L)) {
                if (!tryBootstrapOnce()) {
                    scheduleBackgroundRetry(attempt + 1);
                }
            } else {
                scheduleBackgroundRetry(attempt + 1);
            }
        }, delaySec, TimeUnit.SECONDS);
    }
}
