// Verifies English captions storage, VTT rolling-dup upload, Gemini translation queue, glossary, caps, restart recovery, windowed student reads, rate limits & SQL guards.
package com.arabicquest;

import com.arabicquest.config.SensitiveEndpointRateLimitFilter;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:phase23_captions_db;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.arabicquest.Phase23EnglishCaptionsTest$SqlGuardInspector",
        "ADMIN_USERNAME=p23admin", "ADMIN_PASSWORD=Phase23StrongPass!2026", "ADMIN_SECRET_PATH=p23-secret-hq",
        "JWT_SECRET=phase23-captions-jwt-secret-key-over-32-chars-high-entropy",
        "GEMINI_API_KEY=mock-gemini-key-p23",
        "CAPTION_ALLOW_PAID_FALLBACK=false",
        "CAPTION_DAILY_CALL_CAP=100"
})
class Phase23EnglishCaptionsTest {

    public static class SqlGuardInspector implements StatementInspector {
        static final CopyOnWriteArrayList<String> QUERIES = new CopyOnWriteArrayList<>();
        @Override public String inspect(String sql) { if (sql != null) QUERIES.add(sql.toLowerCase(Locale.ROOT)); return sql; }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private SensitiveEndpointRateLimitFilter rateLimitFilter;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private EpisodeTranscriptRepository transcriptRepository;
    @Autowired private EpisodeCaptionRepository captionRepository;
    @Autowired private CaptionTranslationJobRepository captionJobRepository;
    @Autowired private CaptionTranslationJobService captionJobService;
    @Autowired private CaptionTranslationService captionTranslationService;
    @Autowired private GeminiTextClient geminiTextClient;
    @Autowired private DeepSeekClient deepSeekClient;
    @Autowired private AiUsageGuard aiUsageGuard;

    private String adminBearer, studentBearer;
    private Playlist course;
    private Episode ep1, ep2;
    private RestTemplate origGeminiRt;

    @BeforeEach
    void setUp() throws Exception {
        rateLimitFilter.resetBuckets();
        SqlGuardInspector.QUERIES.clear();
        origGeminiRt = geminiTextClient.getRestTemplate();
        captionTranslationService.setAllowPaidFallback(false);
        aiUsageGuard.setDailyCallCap(500);
        aiUsageGuard.setCaptionDailyCallCap(100);
        deepSeekClient.setApiKey("");

        String adm = mockMvc.perform(post("/api/auth/login").header("X-Forwarded-For", "10.230.0.1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"p23admin\",\"password\":\"Phase23StrongPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        adminBearer = "Bearer " + objectMapper.readTree(adm).get("token").asText();

        if (playlistRepository.findByYoutubePlaylistId("PL_CAP_23").isEmpty()) {
            Playlist p = new Playlist("Captions History", "PL_CAP_23", "Captions test course");
            p.setPublished(true);
            course = playlistRepository.save(p);
            ep1 = episodeRepository.save(new Episode(course, 1, "Lecture One", "vidCapP23_01", 900));
            ep2 = episodeRepository.save(new Episode(course, 2, "Lecture Two", "vidCapP23_02", 900));
            mockMvc.perform(post("/api/admin/students").header(HttpHeaders.AUTHORIZATION, adminBearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"fullName\":\"Caption Student\",\"username\":\"p23student\",\"password\":\"StudentPass!2026\"}"))
                    .andExpect(status().isOk());
        } else {
            course = playlistRepository.findByYoutubePlaylistId("PL_CAP_23").orElseThrow();
            List<Episode> eps = episodeRepository.findActiveByPlaylistIdOrderByEpisodeNumberAsc(course.getId());
            ep1 = eps.get(0);
            ep2 = eps.get(1);
        }

        String st = mockMvc.perform(post("/api/auth/login").header("X-Forwarded-For", "10.230.0.2")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"p23student\",\"password\":\"StudentPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        studentBearer = "Bearer " + objectMapper.readTree(st).get("token").asText();
    }

    @AfterEach
    void tearDown() {
        geminiTextClient.setRestTemplate(origGeminiRt);
        deepSeekClient.setRestTemplate(new RestTemplate());
        deepSeekClient.setApiKey("");
        captionTranslationService.setAllowPaidFallback(false);
        aiUsageGuard.setCaptionDailyCallCap(100);
        rateLimitFilter.resetBuckets();
    }

    @Test
    void vttRollingDupsWindowGzipEtagLocked403Admin403AndSqlGuards() throws Exception {
        mockMvc.perform(get("/api/admin/captions/status").header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/captions/glossary").header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/captions/courses/" + course.getId() + "/translate-next")
                .header(HttpHeaders.AUTHORIZATION, studentBearer).contentType(MediaType.APPLICATION_JSON).content("{\"limit\":1}"))
                .andExpect(status().isForbidden());

        String vtt = """
                WEBVTT

                00:00:05.000 --> 00:00:10.000
                Welcome to <b>Arabic Quest</b>

                00:00:10.000 --> 00:00:15.000
                Welcome to <b>Arabic Quest</b>
                Visit https://spam.example.com for more

                00:11:40.000 --> 00:11:50.000
                Later closing remarks
                """;
        String previewBody = objectMapper.writeValueAsString(Map.of(
                "playlistId", course.getId(), "confirmSave", false,
                "files", List.of(Map.of("fileName", "ep_vidCapP23_01_en.vtt", "content", vtt))));
        mockMvc.perform(post("/api/admin/captions/upload").header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON).content(previewBody))
                .andExpect(status().isOk()).andExpect(jsonPath("$.savedCount").value(0)).andExpect(jsonPath("$.matchedCount").value(1));

        String saveBody = objectMapper.writeValueAsString(Map.of(
                "playlistId", course.getId(), "confirmSave", true,
                "files", List.of(Map.of("fileName", "ep_vidCapP23_01_en.vtt", "content", vtt))));
        mockMvc.perform(post("/api/admin/captions/upload").header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON).content(saveBody))
                .andExpect(status().isOk()).andExpect(jsonPath("$.savedCount").value(1)).andExpect(jsonPath("$.files[0].cueCount").value(3));

        MvcResult winRes = mockMvc.perform(get("/api/student/episodes/" + ep1.getId() + "/captions?from=0&to=120")
                .header(HttpHeaders.AUTHORIZATION, studentBearer).header(HttpHeaders.ACCEPT_ENCODING, "gzip"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_ENCODING, "gzip"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("private")))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn();

        byte[] gz = winRes.getResponse().getContentAsByteArray();
        String jsonStr;
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            jsonStr = new String(gis.readAllBytes(), StandardCharsets.UTF_8);
        }
        JsonNode root = objectMapper.readTree(jsonStr);
        assertThat(root.get("available").asBoolean()).isTrue();
        assertThat(root.get("source").asText()).isEqualTo("UPLOAD");
        assertThat(root.get("cues")).hasSize(2);
        assertThat(root.get("cues").get(0).get("text").asText()).isEqualTo("Welcome to Arabic Quest");
        assertThat(root.get("cues").get(1).get("text").asText()).doesNotContain("https://").contains("Visit");

        String etag = winRes.getResponse().getHeader(HttpHeaders.ETAG);
        mockMvc.perform(get("/api/student/episodes/" + ep1.getId() + "/captions?from=0&to=120")
                .header(HttpHeaders.AUTHORIZATION, studentBearer).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        mockMvc.perform(get("/api/student/episodes/" + ep2.getId() + "/captions?from=0&to=120")
                .header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());

        SqlGuardInspector.QUERIES.clear();
        mockMvc.perform(get("/api/admin/captions/status?courseId=" + course.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/captions/jobs").header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/captions/requests").header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk());
        mockMvc.perform(get("/api/student/episodes?courseId=" + course.getId()).header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isOk());

        assertThat(SqlGuardInspector.QUERIES).isNotEmpty()
                .noneMatch(sql -> sql.contains("cues_json") || sql.contains("plain_text") || sql.contains("quality_report"));
    }

    @Test
    void glossaryCueCountValidationSanitizingSeparateCapAndNoPaidFallback() throws Exception {
        captionRepository.findByEpisodeId(ep2.getId()).ifPresent(captionRepository::delete);
        if (transcriptRepository.findByEpisodeId(ep2.getId()).isEmpty()) {
            transcriptRepository.save(new EpisodeTranscript(ep2, "UPLOAD",
                    "[{\"startSeconds\":5,\"endSeconds\":12,\"text\":\"مرحبا بكم في بيت الحكمة\"},"
                            + "{\"startSeconds\":12,\"endSeconds\":20,\"text\":\"دراسة علمية طويلة للترجمة\"}]",
                    "مرحبا بكم في بيت الحكمة دراسة علمية طويلة للترجمة", 10, "PASS", "{\"passed\":true}"));
        }
        mockMvc.perform(post("/api/admin/captions/glossary").header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arabicTerm\":\"بيت الحكمة\",\"preferredEnglish\":\"House of Wisdom\"}"))
                .andExpect(status().isOk());

        RestTemplate mismatchRt = mock(RestTemplate.class);
        when(mismatchRt.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok(geminiWrap("{\"translations\":[\"Only one cue returned\"]}")));
        geminiTextClient.setRestTemplate(mismatchRt);

        CaptionTranslationJob failedJob = captionJobService.enqueueEpisode(ep2.getId());
        CaptionTranslationJob finishedBad = captionJobService.awaitJob(failedJob.getId(), 5000);
        assertThat(finishedBad.getStatus()).isEqualTo("FAILED");
        assertThat(finishedBad.getSanitizedError()).containsIgnoringCase("mismatch");
        assertThat(captionRepository.existsByEpisodeId(ep2.getId())).isFalse();

        List<String> capturedReq = new ArrayList<>();
        String longSafe = "House of Wisdom <i>study</i> http://bad.url " + "A".repeat(200);
        RestTemplate goodRt = mock(RestTemplate.class);
        when(goodRt.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenAnswer(inv -> {
                    HttpEntity<String> ent = inv.getArgument(2);
                    capturedReq.add(ent.getBody());
                    String inner = objectMapper.writeValueAsString(Map.of("translations", List.of(longSafe, "Second line ok")));
                    return ResponseEntity.ok(geminiWrap(inner));
                });
        geminiTextClient.setRestTemplate(goodRt);

        int quizCallsBefore = ((Number) aiUsageGuard.getDailyUsageSnapshot().get("totalCalls")).intValue();
        int capCallsBefore = aiUsageGuard.getCaptionCallsToday();

        MvcResult qRes = mockMvc.perform(post("/api/admin/captions/courses/" + course.getId() + "/translate-next")
                .header(HttpHeaders.AUTHORIZATION, adminBearer).contentType(MediaType.APPLICATION_JSON).content("{\"limit\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.queuedCount").value(1)).andReturn();
        long okJobId = objectMapper.readTree(qRes.getResponse().getContentAsString()).get("queued").get(0).get("jobId").asLong();
        CaptionTranslationJob completed = captionJobService.awaitJob(okJobId, 5000);
        assertThat(completed.getStatus()).isEqualTo("DONE");
        assertThat(completed.getStage()).isEqualTo("COMPLETED");
        assertThat(capturedReq).anyMatch(body -> body.contains("House of Wisdom"));

        EpisodeCaption savedCap = captionRepository.findByEpisodeId(ep2.getId()).orElseThrow();
        assertThat(savedCap.getSource()).isEqualTo("GEMINI");
        assertThat(savedCap.getCuesJson()).doesNotContain("<i>").doesNotContain("http://");
        JsonNode savedArr = objectMapper.readTree(savedCap.getCuesJson());
        assertThat(savedArr.get(0).get("text").asText().length()).isLessThanOrEqualTo(160);

        assertThat(((Number) aiUsageGuard.getDailyUsageSnapshot().get("totalCalls")).intValue()).isEqualTo(quizCallsBefore);
        assertThat(aiUsageGuard.getCaptionCallsToday()).isGreaterThan(capCallsBefore);

        aiUsageGuard.setCaptionDailyCallCap(aiUsageGuard.getCaptionCallsToday());
        assertThatThrownBy(() -> aiUsageGuard.assertCanCallCaption("gemini")).isInstanceOf(AiUsageGuard.AiCostCapExceededException.class);
        aiUsageGuard.assertCanCall("gemini"); // Quiz budget still unaffected!

        aiUsageGuard.setCaptionDailyCallCap(100); captionRepository.delete(savedCap);
        RestTemplate failGem = mock(RestTemplate.class);
        when(failGem.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "503", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
        RestTemplate mockDs = mock(RestTemplate.class);
        geminiTextClient.setRestTemplate(failGem);
        deepSeekClient.setApiKey("sk-deepseek-should-not-be-called"); deepSeekClient.setRestTemplate(mockDs);
        assertThatThrownBy(() -> captionTranslationService.translateEpisodeFromTranscript(ep2.getId(), null)).isInstanceOf(RuntimeException.class);
        verifyNoInteractions(mockDs);
    }

    @Test
    void studentRequestRateLimitAndStaleJobRecoveryOnRestart() throws Exception {
        for (int i = 2; i >= 0; i--) {
            mockMvc.perform(post("/api/student/episodes/" + ep1.getId() + "/captions/request")
                    .header(HttpHeaders.AUTHORIZATION, studentBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.requestsRemainingToday").value(i));
        }
        mockMvc.perform(post("/api/student/episodes/" + ep1.getId() + "/captions/request")
                .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isTooManyRequests());

        CaptionTranslationJob stale = new CaptionTranslationJob(ep1);
        stale.setStatus("RUNNING");
        stale.setStage("TRANSLATING");
        stale = captionJobRepository.save(stale);

        int recovered = captionJobService.recoverStaleRunningJobs();
        assertThat(recovered).isGreaterThanOrEqualTo(1);
        CaptionTranslationJob after = captionJobRepository.findByIdWithEpisode(stale.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo("FAILED");
        assertThat(after.getSanitizedError()).containsIgnoringCase("restarted");
    }
    private String geminiWrap(String textJson) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", textJson))))),
                "usageMetadata", Map.of("promptTokenCount", 15, "candidatesTokenCount", 25)));
    }
}
