// Verifies that rolling YouTube display updates do not count as repeated speech.
package com.arabicquest;

import com.arabicquest.service.TranscriptParserService;
import com.arabicquest.service.TranscriptQualityGate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class RollingSubtitleTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final TranscriptParserService parser = new TranscriptParserService(mapper);
    private final TranscriptQualityGate gate = new TranscriptQualityGate(mapper);

    @Test
    void rollingArabicPassesAfterRemovingTwoThirdsOfDisplayLines() throws IOException {
        String raw;
        try (var stream = getClass().getResourceAsStream("/capSafeOne1.ar.vtt")) {
            raw = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var displayed = raw.lines().filter(line -> line.matches("^[\\u0600-\\u06FF].*"))
                .map(line -> line.replaceAll("<[^>]+>", "")).toList();
        assertThat(displayed).hasSize(18);
        var spoken = displayed.stream().distinct().toList();
        assertThat(spoken).hasSize(6);
        var parsed = parser.parseSrtOrVtt(raw);
        assertThat(parsed.plainText()).isEqualTo(String.join(" ", spoken));
        assertThat(parsed.wordCount()).isEqualTo(String.join(" ", spoken).split(" ").length);
        assertThat(parsed.cues()).hasSize(6);
        assertThat(parsed.lastCueEndSeconds()).isEqualTo(50);
        var quality = gate.evaluate(parsed, 90);
        assertThat(quality.repeatedLineRatio()).isZero();
        assertThat(quality.passed()).as(quality.reasons().toString()).isTrue();
    }

    @Test
    void growingWindowsAndOverlapsKeepPositiveNonOverlappingTimes() {
        var parsed = parser.parseSrtOrVtt("""
                WEBVTT

                00:00:00.100 --> 00:00:00.300
                أهلا بكم

                00:00:00.300 --> 00:00:03.500
                أهلا بكم في الدرس

                00:00:02.500 --> 00:00:04.000
                أهلا بكم في الدرس الأول

                00:00:04.000 --> 00:00:04.100
                اليوم ندرس التاريخ
                اليوم ندرس التاريخ
                """);
        assertThat(parsed.plainText()).isEqualTo("أهلا بكم في الدرس الأول اليوم ندرس التاريخ");
        int end = 0;
        for (var cue : parsed.cues()) {
            assertThat(cue.startSeconds()).isGreaterThanOrEqualTo(end);
            assertThat(cue.endSeconds()).isGreaterThan(cue.startSeconds());
            end = cue.endSeconds();
        }
    }

    @Test
    void repeatedSpeechAcrossSeparateWindowsStillFails() {
        String pair = "00:00:00.000 --> 00:00:03.000\nهذا هو السطر الأول\n\n"
                + "00:00:03.000 --> 00:00:06.000\nوهذا هو السطر الثاني\n\n";
        var parsed = parser.parseSrtOrVtt(pair.repeat(4));
        assertThat(gate.evaluate(parsed, 60).repeatedLineRatio()).isEqualTo(0.75);
    }
}
