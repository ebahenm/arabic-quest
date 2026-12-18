// Translate aligned subtitle batches and save English captions only after every batch succeeds.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.CaptionSanitizerSupport.CaptionCueDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class CaptionTranslationService {

    public static final int BATCH_SIZE = 25;
    private static final int MIN_SPLIT_SIZE = 5;
    private final CaptionRetry retry;

    private final EpisodeRepository episodeRepo;
    private final EpisodeTranscriptRepository transcriptRepo;
    private final EpisodeCaptionRepository captionRepo;
    private final TranslationGlossaryRepository glossaryRepo;
    private final TranscriptParserService parserService;
    private final GeminiTextClient geminiTextClient;
    private final AiUsageGuard aiUsageGuard;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private DeepSeekClient deepSeekClient;

    @Value("${CAPTION_ALLOW_PAID_FALLBACK:false}")
    private boolean allowPaidFallback = false;

    public CaptionTranslationService(
            EpisodeRepository episodeRepo, EpisodeTranscriptRepository transcriptRepo,
            EpisodeCaptionRepository captionRepo, TranslationGlossaryRepository glossaryRepo,
            TranscriptParserService parserService, GeminiTextClient geminiTextClient,
            AiUsageGuard aiUsageGuard, ObjectMapper objectMapper, CaptionRetry retry) {
        this.retry = retry;
        this.episodeRepo = episodeRepo;
        this.transcriptRepo = transcriptRepo;
        this.captionRepo = captionRepo;
        this.glossaryRepo = glossaryRepo;
        this.parserService = parserService;
        this.geminiTextClient = geminiTextClient;
        this.aiUsageGuard = aiUsageGuard;
        this.objectMapper = objectMapper;
    }

    public void setAllowPaidFallback(boolean allowPaidFallback) {
        this.allowPaidFallback = allowPaidFallback;
    }

    public boolean isAllowPaidFallback() {
        return allowPaidFallback;
    }

    public interface BatchProgressCallback {
        void onBatchDone(int completedBatches, int totalBatches, String providerUsed);
    }

    public EpisodeCaption translateEpisodeFromTranscript(Long episodeId, BatchProgressCallback callback) {
        Episode ep = episodeRepo.findByIdWithPlaylist(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));
        if (captionRepo.existsByEpisodeId(episodeId)) {
            throw new IllegalStateException("Episode already has English captions.");
        }
        EpisodeTranscript transcript = transcriptRepo.findByEpisodeId(episodeId)
                .orElseThrow(() -> new IllegalStateException("Episode has no stored Arabic transcript."));

        List<TranscriptParserService.Cue> sourceCues = parserService.fromCuesJson(transcript.getCuesJson());
        if (sourceCues.isEmpty() && transcript.getPlainText() != null && !transcript.getPlainText().isBlank()) {
            sourceCues = synthesizeFallbackCues(transcript.getPlainText(), Math.max(60, ep.getDurationSeconds()));
        }
        if (sourceCues.isEmpty()) {
            throw new IllegalStateException("Episode transcript has no cues to translate.");
        }

        List<TranslationGlossaryEntry> glossary = glossaryRepo.findAllByOrderByArabicTermAsc();
        int totalBatches = Math.max(1, (int) Math.ceil(sourceCues.size() / (double) BATCH_SIZE));
        List<CaptionCueDto> translatedCues = new ArrayList<>(sourceCues.size());
        boolean usedDeepSeek = false;
        var providers = new CaptionJobProvider(geminiTextClient, deepSeekClient, retry, this::isAllowPaidFallback);

        if (callback != null) callback.onBatchDone(0, totalBatches, "GEMINI");
        for (int b = 0; b < totalBatches; b++) {
            if (b > 0) retry.pause(1000);
            int fromIdx = b * BATCH_SIZE;
            int toIdx = Math.min(sourceCues.size(), fromIdx + BATCH_SIZE);
            List<TranscriptParserService.Cue> batch = sourceCues.subList(fromIdx, toIdx);

            BatchResult batchOut = translateBatch(batch, glossary, providers);
            if ("DEEPSEEK".equals(batchOut.provider())) usedDeepSeek = true;
            translatedCues.addAll(batchOut.cues());
            if (callback != null) {
                callback.onBatchDone(b + 1, totalBatches, batchOut.provider());
            }
        }

        String cuesJson;
        try {
            cuesJson = objectMapper.writeValueAsString(translatedCues);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialize English captions", ex);
        }
        int lastEnd = translatedCues.isEmpty() ? 0 : translatedCues.getLast().endSec();
        int duration = ep.getDurationSeconds() > 0 ? ep.getDurationSeconds() : lastEnd;
        String source = usedDeepSeek ? "DEEPSEEK" : "GEMINI";

        EpisodeCaption saved = new EpisodeCaption(ep, cuesJson, translatedCues.size(), duration, source);
        saved.setCreatedAt(LocalDateTime.now());
        return captionRepo.save(saved);
    }

    private record BatchResult(List<CaptionCueDto> cues, String provider) {}

    private static final class CountMismatch extends IllegalStateException {
        CountMismatch(String message) { super(message); }
    }

    private static final class EmptyTranslation extends IllegalStateException {
        EmptyTranslation(String message) { super(message); }
    }

    private BatchResult translateBatch(
            List<TranscriptParserService.Cue> batch, List<TranslationGlossaryEntry> glossary, CaptionJobProvider providers) {
        try {
            return translateOnce(batch, glossary, providers);
        } catch (CountMismatch | EmptyTranslation | DeepSeekClient.EmptyContentException first) {
            retry.pause(1000);
        }
        try {
            return translateOnce(batch, glossary, providers);
        } catch (CountMismatch | EmptyTranslation | DeepSeekClient.EmptyContentException repeated) {
            int middle = batch.size() / 2;
            // Isolate a blank cue even in a short final batch. Never save a missing translation.
            int minimum = repeated instanceof CountMismatch ? MIN_SPLIT_SIZE : 1;
            if (middle < minimum) throw repeated;
            retry.pause(1000);
            BatchResult left = translateBatch(batch.subList(0, middle), glossary, providers);
            retry.pause(1000);
            BatchResult right = translateBatch(batch.subList(middle, batch.size()), glossary, providers);
            List<CaptionCueDto> combined = new ArrayList<>(left.cues());
            combined.addAll(right.cues());
            String provider = "DEEPSEEK".equals(left.provider()) ? left.provider() : right.provider();
            return new BatchResult(combined, provider);
        }
    }

    private BatchResult translateOnce(
            List<TranscriptParserService.Cue> batch, List<TranslationGlossaryEntry> glossary, CaptionJobProvider providers) {
        aiUsageGuard.assertCanCallCaption("gemini");

        StringBuilder sourceText = new StringBuilder();
        List<String> numberedInputs = new ArrayList<>(batch.size());
        for (int i = 0; i < batch.size(); i++) {
            String txt = batch.get(i).text();
            sourceText.append(txt).append('\n');
            numberedInputs.add("[" + (i + 1) + "] " + txt);
        }

        String prompt = buildTranslationPrompt(numberedInputs, glossary, sourceText.toString());
        String systemInst = "You translate Arabic Islamic history lecture subtitles into clear, natural, accurate English. "
                + "Return ONLY JSON matching {\"translations\": [\"line1\", \"line2\", ...]} with the exact array length requested. "
                + "No HTML tags, no URLs, concise subtitle lines under 160 characters each.";

        CaptionJobProvider.Reply reply = providers.translate(systemInst, prompt);
        List<String> lines = parseTranslationArray(reply.json(), batch.size());
        List<CaptionCueDto> out = new ArrayList<>(batch.size());
        for (int i = 0; i < batch.size(); i++) {
            TranscriptParserService.Cue src = batch.get(i);
            String sanitized = CaptionSanitizerSupport.sanitizeCaptionLine(lines.get(i));
            if (sanitized.isEmpty()) {
                throw new EmptyTranslation("Caption batch returned an empty line at index " + i);
            }
            out.add(new CaptionCueDto(src.startSeconds(), src.endSeconds(), sanitized));
        }
        return new BatchResult(out, reply.provider());
    }

    String buildTranslationPrompt(List<String> lines, List<TranslationGlossaryEntry> glossary, String combinedText) {
        StringBuilder sb = new StringBuilder();
        List<TranslationGlossaryEntry> matched = glossary == null ? List.of() : glossary.stream()
                .filter(g -> g.getArabicTerm() != null && combinedText.contains(g.getArabicTerm()))
                .toList();
        if (!matched.isEmpty()) {
            sb.append("Required glossary translations:\n");
            for (TranslationGlossaryEntry g : matched) {
                sb.append("- ").append(g.getArabicTerm()).append(" => ").append(g.getPreferredEnglish()).append('\n');
            }
            sb.append('\n');
        }
        sb.append("Translate each of the following ").append(lines.size())
          .append(" subtitle lines into English. Return JSON: {\"translations\": [\"...\"]} with exactly ")
          .append(lines.size()).append(" items in the same order. Map each [n] to output position n (1-based). ")
          .append("Never skip, merge, split or reorder cues, even repeated ones. Omit indexes from output strings.\n\n");
        try {
            sb.append(objectMapper.writeValueAsString(lines));
        } catch (Exception ex) {
            for (int i = 0; i < lines.size(); i++) sb.append(i).append(": ").append(lines.get(i)).append('\n');
        }
        return sb.toString();
    }

    List<String> parseTranslationArray(String rawJson, int expectedCount) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new EmptyTranslation("AI caption translation returned empty response.");
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            if (root.isNull() || (root.isTextual() && root.asText().isBlank()) || (root.isObject() && root.isEmpty())) {
                throw new EmptyTranslation("AI caption translation returned empty content.");
            }
            JsonNode arr = root.isArray() ? root : root.path("translations");
            if (!arr.isArray() && root.has("cues")) arr = root.path("cues");
            if (arr.isNull() || (arr.isTextual() && arr.asText().isBlank()) || (arr.isArray() && arr.isEmpty())) {
                throw new EmptyTranslation("AI caption translation returned empty content.");
            }
            if (!arr.isArray()) {
                throw new IllegalStateException("AI caption response missing 'translations' array.");
            }
            if (arr.size() != expectedCount) {
                throw new CountMismatch(
                        "Caption batch cue count mismatch: expected " + expectedCount + " but got " + arr.size());
            }
            List<String> out = new ArrayList<>(expectedCount);
            for (JsonNode n : arr) {
                out.add(n.isTextual() ? n.asText() : n.path("text").asText(""));
            }
            return out;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse AI caption translation JSON: " + ex.getMessage());
        }
    }

    private List<TranscriptParserService.Cue> synthesizeFallbackCues(String plainText, int durationSec) {
        List<TranscriptParserService.TranscriptChunk> chunks = parserService.buildMarkedChunks(null, plainText, durationSec);
        List<TranscriptParserService.Cue> cues = new ArrayList<>();
        for (TranscriptParserService.TranscriptChunk c : chunks) {
            cues.add(new TranscriptParserService.Cue(c.startSeconds(), c.endSeconds(), c.markedText()));
        }
        return cues;
    }
}
