// Verifies Part A: DB-down 503 maintenance & auto-recovery, correlation IDs, System Health, SQL blob guards, JSON/CSV backups, CSP/HSTS/rate limits, and DeepSeek Pass 2/3 DRAFT fallback.
package com.arabicquest;

import com.arabicquest.config.SensitiveEndpointRateLimitFilter;
import com.arabicquest.config.StartupBackgroundBootstrapService;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:phase16_part_a_db;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.arabicquest.Phase16PartAStabilityAndSecurityTest$SqlGuardInspector",
        "ADMIN_USERNAME=p16admin",
        "ADMIN_PASSWORD=Phase16StrongPass!2026",
        "ADMIN_SECRET_PATH=p16-secret-hq",
        "JWT_SECRET=phase16-part-a-jwt-secret-key-with-high-entropy-over-32-chars",
        "GEMINI_API_KEY=mock-gemini-key-p16",
        "ANTHROPIC_API_KEY=mock-claude-key-p16"
})
class Phase16PartAStabilityAndSecurityTest {

    public static class SqlGuardInspector implements StatementInspector {
        static final CopyOnWriteArrayList<String> QUERIES = new CopyOnWriteArrayList<>();

        @Override
        public String inspect(String sql) {
            if (sql != null) QUERIES.add(sql.toLowerCase(Locale.ROOT));
            return sql;
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DatabaseAvailabilityService dbAvailability;
    @Autowired private StartupBackgroundBootstrapService bootstrapService;
    @Autowired private SensitiveEndpointRateLimitFilter rateLimitFilter;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private EpisodeTranscriptRepository transcriptRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private GeminiTextClient geminiTextClient;
    @Autowired private ClaudeClient claudeClient;
    @Autowired private DeepSeekClient deepSeekClient;
    @Autowired private BlindTestService blindTestService;
    @Autowired private AutoApprovalPolicy autoApprovalPolicy;
    @Autowired private CrossModelQuizPipelineService pipelineService;

    private String adminBearer;
    private String studentBearer;
    private Playlist course;
    private Episode episode;
    private HttpServer mockDeepSeekServer;
    private RestTemplate origGeminiRt;
    private RestTemplate origClaudeRt;

    @BeforeEach
    void setUp() throws Exception {
        dbAvailability.setSimulatedOutageForTest(false);
        rateLimitFilter.resetBuckets();
        origGeminiRt = geminiTextClient.getRestTemplate();
        origClaudeRt = claudeClient.getRestTemplate();

        String adminRes = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.160.1.1")
                        .header("X-Forwarded-Proto", "https")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"p16admin\",\"password\":\"Phase16StrongPass!2026\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Secure")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("HttpOnly")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("SameSite=Strict")))
                .andReturn().getResponse().getContentAsString();
        adminBearer = "Bearer " + objectMapper.readTree(adminRes).get("token").asText();

        if (playlistRepository.findAll().isEmpty()) {
            Playlist p = new Playlist("Part A Course", "PL_P16_A", "Resilience test");
            p.setPublished(true);
            course = playlistRepository.save(p);
            episode = episodeRepository.save(new Episode(course, 1, "Ep 1", "vidP16_01", 900));
            episodeRepository.updateVocabularyJsonById(episode.getId(), "[{\"ar\":\"علم\",\"en\":\"knowledge\"}]");
            transcriptRepository.save(new EpisodeTranscript(
                    episode, "UPLOAD",
                    "[{\"startSeconds\":15,\"endSeconds\":45,\"text\":\"درس مفصل حول بيت الحكمة في بغداد والترجمة العلمية.\"}]",
                    "درس مفصل حول بيت الحكمة في بغداد والترجمة العلمية.", 9, "PASS", "{\"passed\":true}"));

            mockMvc.perform(post("/api/admin/students")
                            .header(HttpHeaders.AUTHORIZATION, adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"fullName\":\"Student P16\",\"username\":\"p16student\",\"password\":\"StudentPass!2026\"}"))
                    .andExpect(status().isOk());
        } else {
            course = playlistRepository.findAll().get(0);
            episode = episodeRepository.findAll().get(0);
        }

        String stRes = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.160.1.2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"p16student\",\"password\":\"StudentPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        studentBearer = "Bearer " + objectMapper.readTree(stRes).get("token").asText();
    }

    @AfterEach
    void tearDown() {
        dbAvailability.setSimulatedOutageForTest(false);
        rateLimitFilter.resetBuckets();
        geminiTextClient.setRestTemplate(origGeminiRt);
        claudeClient.setRestTemplate(origClaudeRt);
        deepSeekClient.setApiKey("");
        autoApprovalPolicy.setAutoApproveSingleModel(false);
        if (mockDeepSeekServer != null) {
            mockDeepSeekServer.stop(0);
            mockDeepSeekServer = null;
        }
    }

    @Test
    void databaseOutageServesFriendly503AndAutoRecoversCleanly() throws Exception {
        assertThat(bootstrapService.isBootstrapCompleted()).isTrue();
        dbAvailability.setSimulatedOutageForTest(true);

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"));

        mockMvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("We'll be back soon")));

        mockMvc.perform(get("/p16-secret-hq").accept(MediaType.TEXT_HTML))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("We'll be back soon")));

        mockMvc.perform(get("/api/student/courses").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());

        // Auto-recover when DB returns
        dbAvailability.setSimulatedOutageForTest(false);
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/student/courses").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk());
    }

    @Test
    void systemHealthErrorsCorrelationIdsHeadersRateLimitsAndBackupsWorkWithoutLeaks() throws Exception {
        // Student blocked from admin health & backups
        mockMvc.perform(get("/api/admin/system/health").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
        mockMvc.perform(get("/api/admin/backups/export").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isForbidden());

        // Log sanitized student client error + check security headers
        mockMvc.perform(post("/api/student/client-errors")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"YouTube IFrame player stalled\",\"browser\":\"Samsung Internet 26\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Strict-Transport-Security", org.hamcrest.Matchers.containsString("max-age=31536000")))
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("https://www.youtube.com")));

        mockMvc.perform(get("/api/admin/system/health").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.database.status").value("UP"))
                .andExpect(jsonPath("$.version").isNotEmpty())
                .andExpect(jsonPath("$.recentClientErrors[0].browser").value("Samsung Internet 26"))
                .andExpect(jsonPath("$.aiUsage.dailyCallCap").isNumber());

        // JSON & CSV backups exclude password hashes ($2a$) and transcripts
        String jsonBackup = mockMvc.perform(get("/api/admin/backups/export?format=json")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString(".json")))
                .andReturn().getResponse().getContentAsString();
        assertThat(jsonBackup).contains("restoreNote", "p16student", "Part A Course")
                .doesNotContain("$2a$", "بيت الحكمة", "password");

        String csvBackup = mockMvc.perform(get("/api/admin/backups/export?format=csv")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString(".csv")))
                .andReturn().getResponse().getContentAsString();
        assertThat(csvBackup).contains("STUDENT", "p16student", "Restore instructions")
                .doesNotContain("$2a$", "بيت الحكمة");

        assertThat(Files.exists(Path.of(".github/dependabot.yml"))).isTrue();
        assertThat(Files.readString(Path.of(".github/workflows/ci.yml"))).contains("Secret scan");
    }

    @Test
    void listQueriesNeverSelectTranscriptOrVocabularyBlobsAndRespectPagination() throws Exception {
        SqlGuardInspector.QUERIES.clear();
        for (String path : List.of(
                "/api/student/courses",
                "/api/student/episodes?courseId=" + course.getId(),
                "/api/admin/courses",
                "/api/admin/episodes?courseId=" + course.getId(),
                "/api/admin/attempts?page=0&limit=5",
                "/api/admin/payouts?page=0&limit=5",
                "/api/admin/open-answers?page=0&limit=5",
                "/api/admin/students")) {
            String bearer = path.startsWith("/api/student/") ? studentBearer : adminBearer;
            mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
        }
        assertThat(SqlGuardInspector.QUERIES).isNotEmpty()
                .noneMatch(sql -> sql.contains("transcript_text")
                        || sql.contains("cues_json")
                        || sql.contains("plain_text")
                        || sql.contains("quality_report")
                        || sql.contains("vocabulary_json"));
    }

    @Test
    void deepSeekPass1SucceedsAndCompletesPass2And3AsDraftWhenClaudeAndGeminiFail() throws Exception {
        String pass1 = Phase5GeminiTestSupport.buildMultiFormatPass1Json(objectMapper, "DeepSeekP1", 6, 1);
        String pass2 = Phase5GeminiTestSupport.buildPass2Json(objectMapper, 6, 1);

        mockDeepSeekServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockDeepSeekServer.createContext("/v1/chat/completions", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String content = req.contains("verifiedMcqIndices") ? pass2
                    : (req.contains("blind multiple-choice") ? "{\"answers\":[]}" : pass1);
            String body = objectMapper.writeValueAsString(Map.of(
                    "choices", List.of(Map.of("finish_reason", "stop", "message", Map.of("content", content))),
                    "usage", Map.of("prompt_tokens", 80, "completion_tokens", 60)));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        });
        mockDeepSeekServer.start();

        deepSeekClient.setBaseUrl("http://127.0.0.1:" + mockDeepSeekServer.getAddress().getPort());
        deepSeekClient.setApiKey("sk-deepseek-test-fallback");
        deepSeekClient.setModel("deepseek-chat");
        deepSeekClient.setBackoffBaseMs(0L);
        blindTestService.setBlindTestRuns(1);
        blindTestService.setBackoffBaseMs(0L);
        autoApprovalPolicy.setAutoApproveSingleModel(true); // Even if true, fallback must stay DRAFT!

        RestTemplate failClaude = mock(RestTemplate.class);
        RestTemplate failGemini = mock(RestTemplate.class);
        when(failClaude.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "401 Unauthorized", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
        when(failGemini.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "503 Down", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
        claudeClient.setRestTemplate(failClaude);
        geminiTextClient.setRestTemplate(failGemini);

        Episode dsEp = episodeRepository.save(new Episode(course, 2, "DeepSeek Fallback Ep", "vidP16_02", 600));
        transcriptRepository.save(new EpisodeTranscript(
                dsEp, "UPLOAD",
                "[{\"startSeconds\":10,\"endSeconds\":550,\"text\":\"محاضرة علمية مفصلة حول تطور علم الفلك والبصريات في الحضارة الإسلامية.\"}]",
                "محاضرة علمية مفصلة حول تطور علم الفلك والبصريات في الحضارة الإسلامية.", 11, "PASS", "{\"passed\":true}"));

        CrossModelQuizPipelineService.PipelineResult res = pipelineService.executePipeline(
                dsEp.getId(), "deepseek", null, true, "AUTO", null);

        assertThat(res.savedMcqs()).isEqualTo(6);
        assertThat(res.autoApproved()).isFalse();
        List<Question> saved = questionRepository.findByEpisodeIdWithOptions(dsEp.getId());
        assertThat(saved).hasSize(6).allMatch(q -> q.getStatus() == QuestionStatus.DRAFT && q.isSingleModel());
    }
}
