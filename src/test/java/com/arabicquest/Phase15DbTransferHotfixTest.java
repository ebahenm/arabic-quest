// Verifies DB transfer hotfix: SQL never selects transcript blobs on lists/status/poll, migration is idempotent & non-destructive, and admin JS caches & backs off.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.TranscriptMigrationRunner;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:phase15_db_transfer;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.arabicquest.Phase15DbTransferHotfixTest$SqlCaptureInspector",
        "ADMIN_USERNAME=phase15admin",
        "ADMIN_PASSWORD=Phase15AdminPass!2026",
        "ADMIN_SECRET_PATH=phase15-vault",
        "JWT_SECRET=phase15-jwt-secret-key-with-plenty-of-entropy-over-32-chars",
        "logging.level.com.arabicquest.config.ResponsePayloadSizeLoggingFilter=DEBUG"
})
class Phase15DbTransferHotfixTest {

    public static class SqlCaptureInspector implements StatementInspector {
        static final CopyOnWriteArrayList<String> QUERIES = new CopyOnWriteArrayList<>();

        @Override
        public String inspect(String sql) {
            if (sql != null) {
                QUERIES.add(sql.toLowerCase(Locale.ROOT));
            }
            return sql;
        }

        static void clear() {
            QUERIES.clear();
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private EpisodeTranscriptRepository transcriptRepository;
    @Autowired private GenerationJobRepository generationJobRepository;
    @Autowired private TranscriptMigrationRunner migrationRunner;

    private String adminBearer;
    private String studentBearer;
    private Playlist course;
    private Episode episode;
    private GenerationJob job;

    @BeforeEach
    void setup() throws Exception {
        String adminLogin = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.150.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"phase15admin\",\"password\":\"Phase15AdminPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        adminBearer = "Bearer " + objectMapper.readTree(adminLogin).get("token").asText();

        if (playlistRepository.findAll().isEmpty()) {
            Playlist p = new Playlist("DB Transfer Course", "PL_P15_DB", "Hotfix test course");
            p.setPublished(true);
            course = playlistRepository.save(p);

            episode = episodeRepository.save(new Episode(course, 1, "Episode One", "vidP150001", 1200));
            EpisodeTranscript et = new EpisodeTranscript(
                    episode, "UPLOAD",
                    "[{\"startSeconds\":10,\"endSeconds\":20,\"text\":\"النص العربي المفصل\"}]",
                    "النص العربي المفصل للحلقة الأولى حول التاريخ الإسلامي والعلوم",
                    9, "PASS", "{\"passed\":true}");
            transcriptRepository.save(et);

            job = generationJobRepository.save(new GenerationJob(episode, "claude-sonnet-5-5", false));

            mockMvc.perform(post("/api/admin/students")
                            .header(HttpHeaders.AUTHORIZATION, adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"fullName\":\"Student P15\",\"username\":\"p15student\",\"password\":\"StudentPass!2026\"}"))
                    .andExpect(status().isOk());
        } else {
            course = playlistRepository.findAll().get(0);
            episode = episodeRepository.findAll().get(0);
            job = generationJobRepository.findAll().get(0);
        }

        String stLogin = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.150.0.2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"p15student\",\"password\":\"StudentPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        studentBearer = "Bearer " + objectMapper.readTree(stLogin).get("token").asText();
    }

    @Test
    void studentListsAdminListsAndStatusPollNeverSelectTranscriptBlobs() throws Exception {
        SqlCaptureInspector.clear();
        mockMvc.perform(get("/api/student/episodes").param("courseId", String.valueOf(course.getId()))
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk());
        assertNoTranscriptBlobsSelected("student episodes list");

        SqlCaptureInspector.clear();
        mockMvc.perform(get("/api/student/courses").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/courses").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk());
        assertNoTranscriptBlobsSelected("student & admin course lists");

        SqlCaptureInspector.clear();
        mockMvc.perform(get("/api/admin/episodes/" + episode.getId() + "/transcript")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasTranscript").value(true))
                .andExpect(jsonPath("$.wordCount").value(9))
                .andExpect(jsonPath("$.source").value("UPLOAD"));
        assertNoTranscriptBlobsSelected("admin transcript status");

        SqlCaptureInspector.clear();
        mockMvc.perform(get("/api/admin/episodes/" + episode.getId() + "/text-source")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasTextSource").value(false));
        assertNoTranscriptBlobsSelected("admin text-source metadata");

        SqlCaptureInspector.clear();
        mockMvc.perform(get("/api/admin/episodes/" + episode.getId() + "/generation-jobs/" + job.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(job.getId()))
                .andExpect(jsonPath("$.episodeId").value(episode.getId()));
        assertNoTranscriptBlobsSelected("generation job poll");
        assertThat(SqlCaptureInspector.QUERIES)
                .as("Generation job status poll must not join episodes or quizzes")
                .noneMatch(sql -> sql.contains("join episodes") || sql.contains("join quizzes"));
    }

    @Test
    void migrationCopiesLegacyTranscriptTextIdempotentlyWithoutDeletingData() {
        jdbcTemplate.execute("ALTER TABLE episodes ADD COLUMN IF NOT EXISTS transcript_text TEXT");

        Episode epAuto = episodeRepository.save(new Episode(course, 2, "Legacy Auto", "vidP150002", 600));
        Episode epUpload = episodeRepository.save(new Episode(course, 3, "Legacy Upload", "vidP150003", 600));
        String legacyAuto = "[00:10] درس تاريخي حول بيت الحكمة في بغداد وتطور الترجمة والعلوم.";
        String legacyUpload = "مقالة عربية منظمة حول العلوم والفلك والطب في الأندلس وبغداد.";
        jdbcTemplate.update("UPDATE episodes SET transcript_text = ? WHERE id = ?", legacyAuto, epAuto.getId());
        jdbcTemplate.update("UPDATE episodes SET transcript_text = ? WHERE id = ?", legacyUpload, epUpload.getId());
        jdbcTemplate.update("UPDATE episodes SET transcript_text = ? WHERE id = ?", "Already migrated text", episode.getId());

        TranscriptMigrationRunner.MigrationSummary first = migrationRunner.migrateLegacyEpisodeTranscripts();
        assertThat(first.legacyColumnPresent()).isTrue();
        assertThat(first.migrated()).isEqualTo(2);
        assertThat(first.skipped()).isGreaterThanOrEqualTo(1);
        assertThat(first.failed()).isEqualTo(0);

        EpisodeTranscript autoTr = transcriptRepository.findByEpisodeId(epAuto.getId()).orElseThrow();
        assertThat(autoTr.getSource()).isEqualTo("AUTOFETCH");
        assertThat(autoTr.getWordCount()).isGreaterThan(0);
        assertThat(autoTr.getQualityStatus()).isIn("PASS", "FAIL");

        EpisodeTranscript uploadTr = transcriptRepository.findByEpisodeId(epUpload.getId()).orElseThrow();
        assertThat(uploadTr.getSource()).isEqualTo("UPLOAD");
        assertThat(uploadTr.getWordCount()).isGreaterThan(0);

        // Legacy column data must remain untouched (non-destructive)
        String stillThere = jdbcTemplate.queryForObject(
                "SELECT transcript_text FROM episodes WHERE id = ?", String.class, epAuto.getId());
        assertThat(stillThere).isEqualTo(legacyAuto);

        // Idempotent second run migrates 0 rows
        TranscriptMigrationRunner.MigrationSummary second = migrationRunner.migrateLegacyEpisodeTranscripts();
        assertThat(second.migrated()).isEqualTo(0);
        assertThat(second.failed()).isEqualTo(0);
    }

    @Test
    void adminModulesShareTranscriptStatusCacheAndUseVisibilityBackoffPolling() throws Exception {
        Path root = Path.of("src/main/resources/private-hq");
        String cacheJs = Files.readString(root.resolve("data/transcript-status-cache.js"));
        String pillsJs = Files.readString(root.resolve("components/generator-status-pills.js"));
        String uploadJs = Files.readString(root.resolve("pages/transcript-upload.js"));
        String textJs = Files.readString(root.resolve("pages/text-source-import.js"));
        String qbmJs = Files.readString(root.resolve("pages/question-bank-manager.js"));
        String adminHtml = Files.readString(root.resolve("admin.html"));

        assertThat(adminHtml).contains("data/transcript-status-cache.js");
        assertThat(pillsJs).contains("TranscriptStatusCache");
        assertThat(uploadJs).contains("TranscriptStatusCache");
        assertThat(textJs).contains("TranscriptStatusCache");
        assertThat(qbmJs).contains("document.hidden", "visibilitychange", "5000");
        for (String js : List.of(cacheJs, pillsJs, uploadJs, textJs, qbmJs)) {
            assertThat(js).doesNotContain("innerHTML");
        }
    }

    private void assertNoTranscriptBlobsSelected(String label) {
        assertThat(SqlCaptureInspector.QUERIES).as("Expected SQL queries for " + label).isNotEmpty();
        assertThat(SqlCaptureInspector.QUERIES)
                .as("SQL for %s must never select transcript_text, cues_json, plain_text, or quality_report", label)
                .noneMatch(sql -> sql.contains("transcript_text")
                        || sql.contains("cues_json")
                        || sql.contains("plain_text")
                        || sql.contains("quality_report"));
    }
}
