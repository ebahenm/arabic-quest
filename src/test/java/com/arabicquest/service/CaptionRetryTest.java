// Exercise caption retries and recursive alignment recovery without real network calls or sleeps.
package com.arabicquest.service;

import com.arabicquest.model.Episode;
import com.arabicquest.model.EpisodeCaption;
import com.arabicquest.model.EpisodeTranscript;
import com.arabicquest.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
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

    private final GeminiTextClient gemini = mock(GeminiTextClient.class);
    private final DeepSeekClient paid = mock(DeepSeekClient.class);
    private final ObjectMapper mapper = new ObjectMapper();

    private CaptionTranslationService translation(int count) {
        var episodes = mock(EpisodeRepository.class);
        var transcripts = mock(EpisodeTranscriptRepository.class);
        var captions = mock(EpisodeCaptionRepository.class);
        var glossary = mock(TranslationGlossaryRepository.class);
        var parser = new TranscriptParserService(mapper);
        var service = new CaptionTranslationService(episodes, transcripts, captions, glossary, parser,
                gemini, budget, mapper, retry);
        Episode ep = new Episode(null, 1, "History", "video", 120);
        when(episodes.findByIdWithPlaylist(1L)).thenReturn(Optional.of(ep));
        var source = IntStream.range(0, count).mapToObj(i -> new TranscriptParserService.Cue(i, i + 1, "درس " + i)).toList();
        var transcript = new EpisodeTranscript(ep, "UPLOAD", parser.toCuesJson(source), "", 52, "PASS", "{}");
        when(transcripts.findByEpisodeId(1L)).thenReturn(Optional.of(transcript));
        when(captions.save(any(EpisodeCaption.class))).thenAnswer(inv -> inv.getArgument(0));
        when(gemini.isConfigured()).thenReturn(true);
        ReflectionTestUtils.setField(service, "deepSeekClient", paid);
        return service;
    }

    private String translations(int count) throws Exception {
        return mapper.writeValueAsString(Map.of("translations", Collections.nCopies(count, "Lesson")));
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 503})
    void overloadedGeminiSwitchesOnceAndTheNextJobStartsFresh(int status) throws Exception {
        var service = translation(26);
        service.setAllowPaidFallback(true);
        when(paid.isConfigured()).thenReturn(true);
        RuntimeException overload = status == 429
                ? new com.arabicquest.config.TooManyRequestsException("Rate limited", 30)
                : new GeminiTextClient.TransportFailure(503, "Unavailable");
        when(gemini.callTextJson(anyString(), anyString())).thenThrow(overload)
                .thenReturn(translations(25), translations(1));
        when(paid.callChatJson(anyString(), anyString(), anyInt())).thenReturn(translations(25), translations(1));
        assertThat(service.translateEpisodeFromTranscript(1L, null).getSource()).isEqualTo("DEEPSEEK");
        assertThat(delays).containsExactly(1000L);
        verify(gemini).callTextJson(anyString(), anyString());
        verify(budget, times(2)).recordCaptionCall("deepseek", 0, 0);
        assertThat(service.translateEpisodeFromTranscript(1L, null).getSource()).isEqualTo("GEMINI");
        verify(paid, times(2)).callChatJson(anyString(), anyString(), anyInt());
    }

    @Test
    void blankDeepSeekContentAndAnEmptyCueSplitWithoutReturningToGemini() throws Exception {
        var service = translation(3);
        service.setAllowPaidFallback(true);
        when(paid.isConfigured()).thenReturn(true);
        when(gemini.callTextJson(anyString(), anyString())).thenThrow(new GeminiTextClient.TransportFailure(503, "Busy"));
        when(paid.callChatJson(anyString(), anyString(), anyInt()))
                .thenThrow(new DeepSeekClient.EmptyContentException("DeepSeek response contained empty message content."))
                .thenReturn("{\"translations\":[\"One\",\"<i></i>\",\"Three\"]}",
                        "{\"translations\":[\"One\"]}", "{\"translations\":[\"Two\",\"Three\"]}");
        var saved = service.translateEpisodeFromTranscript(1L, null);
        assertThat(saved.getCuesJson()).containsSubsequence("One", "Two", "Three");
        assertThat(saved.getCueCount()).isEqualTo(3);
        verify(gemini).callTextJson(anyString(), anyString());
        verify(budget, times(4)).recordCaptionCall("deepseek", 0, 0);
    }

    @Test
    void emptyGeminiLineRetriesWithoutPaidCalls() throws Exception {
        var service = translation(2);
        when(gemini.callTextJson(anyString(), anyString()))
                .thenReturn("{\"translations\":[\"One\",\" \"]}", translations(2));
        assertThat(service.translateEpisodeFromTranscript(1L, null).getCueCount()).isEqualTo(2);
        verify(gemini, times(2)).callTextJson(anyString(), anyString());
        verifyNoInteractions(paid);
    }

    @Test
    void retriesThenSplitsAndReassemblesCuesWithOriginalTiming() throws Exception {
        var service = translation(26);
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
