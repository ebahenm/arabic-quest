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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.arabicquest.service.QuizBackfillRunner quizBackfillRunner;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.arabicquest.service.CaptionTranslationJobService captionTranslationJobService;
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
            if (quizBackfillRunner != null) {
                quizBackfillRunner.backfillMissingQuizzes();
            }
            generationJobService.recoverStaleRunningJobs();
            if (captionTranslationJobService != null) {
                captionTranslationJobService.recoverStaleRunningJobs();
            }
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
        EnrollmentSchema.install(jdbcTemplate);
        LibrarySchema.install(jdbcTemplate);
        executePatchQuietly("ALTER TABLE generation_job ADD COLUMN IF NOT EXISTS board_hidden BOOLEAN");
        UnlockRequestSchema.install(jdbcTemplate);
        executePatchQuietly("ALTER TABLE episodes ADD COLUMN IF NOT EXISTS vocabulary_json TEXT");
        executePatchQuietly("ALTER TABLE playlists ADD COLUMN IF NOT EXISTS completion_mode VARCHAR(32)");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS notification_events (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    event_type VARCHAR(50) NOT NULL,
                    student_id BIGINT,
                    student_username VARCHAR(100),
                    episode_id BIGINT,
                    episode_title VARCHAR(255),
                    summary_text VARCHAR(500) NOT NULL,
                    payload_json TEXT,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    read_at TIMESTAMP WITH TIME ZONE
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS admin_notification_settings (
                    id BIGINT PRIMARY KEY,
                    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    telegram_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    inactive_days_threshold INTEGER NOT NULL DEFAULT 3,
                    enabled_events_csv VARCHAR(500) NOT NULL,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_push_subscriptions (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL,
                    endpoint VARCHAR(1000) NOT NULL UNIQUE,
                    p256dh_key VARCHAR(255) NOT NULL,
                    auth_key VARCHAR(255) NOT NULL,
                    user_agent VARCHAR(200),
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_reminder_settings (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL UNIQUE,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    student_muted BOOLEAN NOT NULL DEFAULT FALSE,
                    preferred_time VARCHAR(10) NOT NULL DEFAULT '19:00',
                    days_of_week_csv VARCHAR(80) NOT NULL DEFAULT 'MON,TUE,WED,THU,FRI,SAT,SUN',
                    timezone VARCHAR(64) NOT NULL DEFAULT 'America/New_York',
                    quiet_hours_start VARCHAR(10) NOT NULL DEFAULT '22:00',
                    quiet_hours_end VARCHAR(10) NOT NULL DEFAULT '08:00',
                    last_reminder_at TIMESTAMP WITH TIME ZONE,
                    consecutive_ignored_days INTEGER NOT NULL DEFAULT 0
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_banner_notifications (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL,
                    event_type VARCHAR(50) NOT NULL,
                    episode_id BIGINT,
                    title VARCHAR(160) NOT NULL,
                    body VARCHAR(350) NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    dismissed_at TIMESTAMP WITH TIME ZONE
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_admin_notes (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL UNIQUE,
                    note_text TEXT,
                    updated_by VARCHAR(100),
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS runtime_settings (
                    setting_key VARCHAR(80) PRIMARY KEY,
                    setting_value VARCHAR(255) NOT NULL,
                    updated_by VARCHAR(100),
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_goal_profiles (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL UNIQUE,
                    weekly_goal_episodes INTEGER NOT NULL DEFAULT 3,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_badge_awards (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL,
                    badge_code VARCHAR(48) NOT NULL,
                    awarded_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    CONSTRAINT uk_student_badge UNIQUE (student_id, badge_code)
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS student_episode_notes (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL,
                    episode_id BIGINT NOT NULL,
                    note_text TEXT,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    CONSTRAINT uk_student_episode_note UNIQUE (student_id, episode_id)
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS episode_english_captions (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    episode_id BIGINT NOT NULL UNIQUE,
                    cues_json TEXT,
                    cue_count INTEGER NOT NULL DEFAULT 0,
                    duration_seconds INTEGER NOT NULL DEFAULT 0,
                    source VARCHAR(20) NOT NULL DEFAULT 'UPLOAD',
                    created_at TIMESTAMP NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS translation_glossary (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    arabic_term VARCHAR(120) NOT NULL UNIQUE,
                    preferred_english VARCHAR(160) NOT NULL,
                    created_at TIMESTAMP NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS caption_requests (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    student_id BIGINT NOT NULL,
                    episode_id BIGINT NOT NULL,
                    created_at TIMESTAMP NOT NULL
                )""");
        executePatchQuietly("""
                CREATE TABLE IF NOT EXISTS caption_translation_job (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    episode_id BIGINT NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    stage VARCHAR(60),
                    progress INTEGER DEFAULT 0,
                    provider VARCHAR(30),
                    total_batches INTEGER DEFAULT 0,
                    completed_batches INTEGER DEFAULT 0,
                    cue_count INTEGER DEFAULT 0,
                    sanitized_error TEXT,
                    created_at TIMESTAMP NOT NULL,
                    started_at TIMESTAMP,
                    updated_at TIMESTAMP,
                    completed_at TIMESTAMP
                )""");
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
