// Checks English caption deletion scope, upload language guards and translation skip messages.
package com.arabicquest;

import com.arabicquest.model.Episode;
import com.arabicquest.model.EpisodeTranscript;
import com.arabicquest.model.Playlist;
import com.arabicquest.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:caption_safety;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_SECRET_PATH=caption-test-hq", "JWT_SECRET=${random.uuid}"
})
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
class CaptionAdminSafetyTest {
    private static final String API = "/api/admin/captions";
    private static final String ENGLISH = "Welcome to the lesson on بيت الحكمة";
    @Autowired MockMvc mvc;
    @Autowired PlaylistRepository courses;
    @Autowired EpisodeRepository episodes;
    @Autowired EpisodeCaptionRepository captions;
    @Autowired EpisodeTranscriptRepository transcripts;
    private Playlist course;
    private Episode first, second;

    @BeforeEach
    void setUp() {
        course = courses.save(new Playlist("Course", "PL_CAP_SAFE", "Test"));
        first = episodes.save(new Episode(course, 1, "First", "capSafeOne1", 90));
        second = episodes.save(new Episode(course, 2, "Second", "capSafeTwo2", 90));
    }

    private ResultActions upload(Episode ep, String suffix, String text, boolean save) throws Exception {
        String content = "WEBVTT\n\n00:00:01.000 --> 00:00:05.000\n" + text + "\n";
        var file = new MockMultipartFile("files", ep.getYoutubeVideoId() + suffix, "text/vtt",
                content.getBytes(StandardCharsets.UTF_8));
        return mvc.perform(multipart(API + "/upload-multipart").file(file)
                        .param("confirmSave", String.valueOf(save)))
                .andExpect(status().isOk());
    }

    private void saveEnglish(Episode ep) throws Exception {
        upload(ep, ".en.vtt", ENGLISH, true).andExpect(jsonPath("$.savedCount").value(1));
    }

    @Test
    void clearOnlyTargetEnglishAndKeepArabic() throws Exception {
        Playlist other = courses.save(new Playlist("Other", "PL_CAP_OTHER", "Test"));
        Episode outside = episodes.save(new Episode(other, 1, "Other", "capSafeOut3", 90));
        saveEnglish(first);
        saveEnglish(second);
        saveEnglish(outside);
        for (Episode ep : new Episode[]{first, second}) {
            transcripts.save(new EpisodeTranscript(ep, "UPLOAD", "[]", "نص عربي", 2, "PASS", "{}"));
        }
        mvc.perform(delete(API + "/" + first.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedCount").value(1));
        assertThat(captions.existsByEpisodeId(first.getId())).isFalse();
        assertThat(captions.existsByEpisodeId(second.getId())).isTrue();
        mvc.perform(delete(API).param("courseId", course.getId().toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedCount").value(1));
        assertThat(captions.existsByEpisodeId(second.getId())).isFalse();
        assertThat(captions.existsByEpisodeId(outside.getId())).isTrue();
        assertThat(transcripts.existsByEpisodeId(first.getId())).isTrue();
        assertThat(transcripts.existsByEpisodeId(second.getId())).isTrue();
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    void studentsCannotClearEitherScope() throws Exception {
        mvc.perform(delete(API + "/" + first.getId())).andExpect(status().isForbidden());
        mvc.perform(delete(API).param("courseId", course.getId().toString())).andExpect(status().isForbidden());
    }

    @Test
    void previewAndSaveRollingArabicTranscript() throws Exception {
        String name = "capSafeOne1.ar.vtt";
        try (var stream = getClass().getResourceAsStream("/" + name)) {
            var file = new MockMultipartFile("files", name, "text/vtt", stream.readAllBytes());
            for (boolean save : new boolean[]{false, true}) {
                mvc.perform(multipart("/api/admin/transcripts/upload-multipart").file(file)
                                .param("playlistId", course.getId().toString()).param("confirmSave", String.valueOf(save)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.files[0].qualityStatus").value("PASS"))
                        .andExpect(jsonPath("$.files[0].cueCount").value(6))
                        .andExpect(jsonPath("$.files[0].saved").value(save));
                assertThat(transcripts.existsByEpisodeId(first.getId())).isEqualTo(save);
                assertThat(captions.existsByEpisodeId(first.getId())).isFalse();
            }
        }
    }

    @Test
    void rejectArabicDuringPreviewAndSave() throws Exception {
        for (boolean save : new boolean[]{false, true}) {
            for (String suffix : new String[]{".AR.VTT", ".ar.srt", ".vtt"}) {
                String text = suffix.equals(".vtt") ? "مرحبا بكم في هذا الدرس Test" : ENGLISH;
                upload(first, suffix, text, save)
                        .andExpect(jsonPath("$.files[0].matchStatus").value("REJECTED_ARABIC"))
                        .andExpect(jsonPath("$.files[0].reason").value(
                                "Arabic file detected — upload this in Arabic Transcript Upload first, then click Translate next N episodes."))
                        .andExpect(jsonPath("$.savedCount").value(0));
            }
        }
        assertThat(captions.existsByEpisodeId(first.getId())).isFalse();
    }

    @Test
    void explainsBothSkipReasonsWithoutQueueing() throws Exception {
        saveEnglish(first);
        mvc.perform(post(API + "/courses/" + course.getId() + "/translate-next"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queuedCount").value(0))
                .andExpect(jsonPath("$.message", containsString("1 missing Arabic transcript")))
                .andExpect(jsonPath("$.message", containsString("1 already has English captions")));
    }
}
