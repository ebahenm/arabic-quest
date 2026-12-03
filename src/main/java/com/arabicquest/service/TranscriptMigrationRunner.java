// One-time idempotent startup migration copying legacy episodes.transcript_text rows into episode_transcript without altering or dropping the old column.
package com.arabicquest.service;

import com.arabicquest.model.Episode;
import com.arabicquest.model.EpisodeTranscript;
import com.arabicquest.repository.EpisodeRepository;
import com.arabicquest.repository.EpisodeTranscriptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSetMetaData;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Component
@Order(200)
public class TranscriptMigrationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(TranscriptMigrationRunner.class);
    private static final Pattern AUTOFETCH_TIMESTAMP_PATTERN = Pattern.compile("(?m)(^\\[(?:\\d+:)?\\d{1,2}:\\d{2}]|-->)");

    private final JdbcTemplate jdbcTemplate;
    private final EpisodeRepository episodeRepository;
    private final EpisodeTranscriptRepository transcriptRepository;
    private final TranscriptParserService parserService;
    private final TranscriptQualityGate qualityGate;

    public TranscriptMigrationRunner(
            JdbcTemplate jdbcTemplate,
            EpisodeRepository episodeRepository,
            EpisodeTranscriptRepository transcriptRepository,
            TranscriptParserService parserService,
            TranscriptQualityGate qualityGate) {
        this.jdbcTemplate = jdbcTemplate;
        this.episodeRepository = episodeRepository;
        this.transcriptRepository = transcriptRepository;
        this.parserService = parserService;
        this.qualityGate = qualityGate;
    }

    public record MigrationSummary(boolean legacyColumnPresent, int migrated, int skipped, int failed) {}

    @Override
    public void run(ApplicationArguments args) {
        // Triggered safely by StartupBackgroundBootstrapService (immediately if DB is up, or retried in background when DB recovers).
    }

    public MigrationSummary migrateLegacyEpisodeTranscripts() {
        if (!hasLegacyTranscriptColumn()) {
            log.info("Transcript migration: skipped (legacy episodes.transcript_text column not present).");
            return new MigrationSummary(false, 0, 0, 0);
        }

        List<Long> candidateIds = jdbcTemplate.queryForList("""
                SELECT e.id
                FROM episodes e
                LEFT JOIN episode_transcript et ON et.episode_id = e.id
                WHERE et.id IS NULL
                  AND e.transcript_text IS NOT NULL
                  AND TRIM(e.transcript_text) <> ''
                ORDER BY e.id ASC
                """, Long.class);

        Integer alreadyPresentCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM episodes e
                JOIN episode_transcript et ON et.episode_id = e.id
                WHERE e.transcript_text IS NOT NULL
                  AND TRIM(e.transcript_text) <> ''
                """, Integer.class);
        int skipped = alreadyPresentCount != null ? alreadyPresentCount : 0;

        int migrated = 0;
        int failed = 0;
        for (Long episodeId : candidateIds) {
            try {
                if (transcriptRepository.existsByEpisodeId(episodeId)) {
                    skipped++;
                    continue;
                }
                LegacyRow row = fetchLegacyRow(episodeId);
                if (row == null || row.transcriptText() == null || row.transcriptText().isBlank()) {
                    skipped++;
                    continue;
                }
                migrateSingleEpisode(row);
                migrated++;
            } catch (Exception ex) {
                failed++;
                log.warn("Transcript migration: failed for episode {}: {}", episodeId, ex.getMessage());
            }
        }

        log.info("Transcript migration complete: migrated={}, skipped={}, failed={}", migrated, skipped, failed);
        return new MigrationSummary(true, migrated, skipped, failed);
    }

    private void migrateSingleEpisode(LegacyRow row) {
        String rawText = row.transcriptText().trim();
        String source = detectSource(rawText);
        int duration = row.durationSeconds() != null && row.durationSeconds() > 0 ? row.durationSeconds() : 1800;

        TranscriptParserService.ParsedTranscript parsed = parserService.parseSrtOrVtt(rawText);
        TranscriptQualityGate.QualityAssessment qa = qualityGate.evaluate(parsed, duration);
        String plainText = !parsed.plainText().isBlank() ? parsed.plainText() : rawText;
        int wordCount = parsed.wordCount() > 0 ? parsed.wordCount() : countWords(plainText);

        Episode episodeRef = episodeRepository.getReferenceById(row.episodeId());
        EpisodeTranscript entity = new EpisodeTranscript();
        entity.setEpisode(episodeRef);
        entity.setSource(source);
        entity.setCuesJson(parserService.toCuesJson(parsed.cues()));
        entity.setPlainText(plainText);
        entity.setWordCount(wordCount);
        entity.setQualityStatus(qa.status());
        entity.setQualityReport(qualityGate.toReportJson(qa));
        entity.setUseAnyway(false);
        entity.setUploadedAt(LocalDateTime.now());
        transcriptRepository.save(entity);
    }

    private LegacyRow fetchLegacyRow(Long episodeId) {
        List<LegacyRow> rows = jdbcTemplate.query(
                "SELECT id, duration_seconds, transcript_text FROM episodes WHERE id = ?",
                (rs, rowNum) -> new LegacyRow(
                        rs.getLong("id"),
                        (Integer) rs.getObject("duration_seconds"),
                        rs.getString("transcript_text")),
                episodeId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean hasLegacyTranscriptColumn() {
        try {
            Boolean exists = jdbcTemplate.query("SELECT * FROM episodes WHERE 1 = 0", rs -> {
                ResultSetMetaData meta = rs.getMetaData();
                int cols = meta.getColumnCount();
                for (int i = 1; i <= cols; i++) {
                    if ("transcript_text".equalsIgnoreCase(meta.getColumnName(i))
                            || "transcript_text".equalsIgnoreCase(meta.getColumnLabel(i))) {
                        return true;
                    }
                }
                return false;
            });
            return Boolean.TRUE.equals(exists);
        } catch (Exception ex) {
            return false;
        }
    }

    static String detectSource(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "UPLOAD";
        }
        return AUTOFETCH_TIMESTAMP_PATTERN.matcher(rawText).find() ? "AUTOFETCH" : "UPLOAD";
    }

    private static int countWords(String text) {
        return (text == null || text.isBlank()) ? 0 : text.trim().split("\\s+").length;
    }

    private record LegacyRow(Long episodeId, Integer durationSeconds, String transcriptText) {}
}
