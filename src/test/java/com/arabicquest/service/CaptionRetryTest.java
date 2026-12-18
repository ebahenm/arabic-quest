// Exercise caption retries and recursive alignment recovery without real network calls or sleeps.
package com.arabicquest.service;

import com.arabicquest.model.Episode;
import com.arabicquest.model.EpisodeCaption;
import com.arabicquest.model.EpisodeTranscript;
import com.arabicquest.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpServerErrorException;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CaptionRetryTest {
    private final AiUsageGuard budget = mock(AiUsageGuard.class);
    private final List<Long> delays = new ArrayList<>();
    private final CaptionRetry retry = new CaptionRetry(budget) {
        @Override void pause(long millis) { delays.add(millis); }
    };

    CaptionRetryTest() {
        when(budget.enterCaptionBudgetScope()).thenAnswer(inv -> mock(AiUsageGuard.CaptionBudgetScope.class));
    }

    @Test
    void recoversAfter503AndChargesBothAttempts() {
        AtomicInteger calls = new AtomicInteger();
        String result = retry.gemini(() -> {
            if (calls.incrementAndGet() == 1) throw new GeminiTextClient.TransportFailure(503, "Unavailable");
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(delays).containsExactly(2000L);
        verify(budget, times(2)).recordCaptionCall("gemini", 0, 0);
    }

    @Test
    void neverExceedsFourAttemptsOrRetriesTheDailyCap() {
        assertThatThrownBy(() -> retry.gemini(() -> {
            throw new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE);
        })).isInstanceOf(HttpServerErrorException.class);
        verify(budget, times(4)).recordCaptionCall("gemini", 0, 0);
        assertThat(delays).containsExactly(2000L, 5000L, 10000L);
        doThrow(new AiUsageGuard.AiCostCapExceededException("limit")).when(budget).assertCanCallCaption("gemini");
        assertThatThrownBy(() -> retry.gemini(() -> "unexpected")).isInstanceOf(AiUsageGuard.AiCostCapExceededException.class);
        assertThat(delays).hasSize(3);
    }

    @Test
    void retriesThenSplitsAndReassemblesCuesWithOriginalTiming() throws Exception {
        var episodes = mock(EpisodeRepository.class);
        var transcripts = mock(EpisodeTranscriptRepository.class);
        var captions = mock(EpisodeCaptionRepository.class);
        var glossary = mock(TranslationGlossaryRepository.class);
        var gemini = mock(GeminiTextClient.class);
        var mapper = new ObjectMapper();
        var parser = new TranscriptParserService(mapper);
        var service = new CaptionTranslationService(episodes, transcripts, captions, glossary, parser,
                gemini, budget, mapper, retry);
        Episode ep = new Episode(null, 1, "History", "video", 120);
        when(episodes.findByIdWithPlaylist(1L)).thenReturn(Optional.of(ep));
        var source = IntStream.range(0, 26).mapToObj(i -> new TranscriptParserService.Cue(i, i + 1, "درس " + i)).toList();
        var transcript = new EpisodeTranscript(ep, "UPLOAD", parser.toCuesJson(source), "", 52, "PASS", "{}");
        when(transcripts.findByEpisodeId(1L)).thenReturn(Optional.of(transcript));
        when(captions.save(any(EpisodeCaption.class))).thenAnswer(inv -> inv.getArgument(0));
        when(gemini.isConfigured()).thenReturn(true);
        List<Integer> sizes = new ArrayList<>();
        when(gemini.callTextJson(anyString(), anyString())).thenAnswer(inv -> {
            String prompt = inv.getArgument(1);
            var inputs = mapper.readTree(prompt.substring(prompt.lastIndexOf("\n\n") + 2));
            sizes.add(inputs.size());
            if (inputs.size() > 10) return "{\"translations\":[]}";
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < inputs.size(); i++) {
                String text = inputs.get(i).asText();
                assertThat(text).startsWith("[" + (i + 1) + "] ");
                lines.add("Lesson " + text.substring(text.lastIndexOf(' ') + 1));
            }
            return mapper.writeValueAsString(Map.of("translations", lines));
        });
        List<Integer> progress = new ArrayList<>();
        EpisodeCaption saved = service.translateEpisodeFromTranscript(1L, (done, total, provider) -> {
            assertThat(total).isEqualTo(2);
            progress.add(done);
        });
        assertThat(sizes).containsExactly(25, 25, 12, 12, 6, 6, 13, 13, 6, 7, 1);
        assertThat(progress).containsExactly(0, 1, 2);
        var output = mapper.readTree(saved.getCuesJson());
        assertThat(output.size()).isEqualTo(26);
        for (int i = 0; i < 26; i++) {
            assertThat(output.get(i).get("text").asText()).isEqualTo("Lesson " + i);
            assertThat(output.get(i).get("startSec").asInt()).isEqualTo(i);
            assertThat(output.get(i).get("endSec").asInt()).isEqualTo(i + 1);
        }
    }
}
