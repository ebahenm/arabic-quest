// Centralizes reading and writing EpisodeTranscript records so Episode never maps or eagerly loads transcript_text.
package com.arabicquest.service;

import com.arabicquest.model.Episode;
import com.arabicquest.model.EpisodeTranscript;
import com.arabicquest.repository.EpisodeTranscriptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class EpisodeTranscriptStorageService {

    private final EpisodeTranscriptRepository transcriptRepository;
    private final TranscriptParserService parserService;
    private final TranscriptQualityGate qualityGate;

    public EpisodeTranscriptStorageService(
            EpisodeTranscriptRepository transcriptRepository,
            TranscriptParserService parserService,
            TranscriptQualityGate qualityGate) {
        this.transcriptRepository = transcriptRepository;
        this.parserService = parserService;
        this.qualityGate = qualityGate;
    }

    @Transactional
    public EpisodeTranscript saveOrUpdateTranscript(
            Episode episode,
            String rawText,
            String source,
            boolean preserveRawPlainText,
            boolean allowUseAnywayWhenFailed) {
        if (episode == null || episode.getId() == null) {
            throw new IllegalArgumentException("Episode must be persisted before saving a transcript.");
        }
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("Transcript content is blank.");
        }
        String trimmed = rawText.trim();
        TranscriptParserService.ParsedTranscript parsed = parserService.parseSrtOrVtt(trimmed);
        TranscriptQualityGate.QualityAssessment qa = qualityGate.evaluate(parsed, episode.getDurationSeconds());

        String plainText = preserveRawPlainText ? trimmed : (!parsed.plainText().isBlank() ? parsed.plainText() : trimmed);
        int wordCount = parsed.wordCount() > 0 ? parsed.wordCount() : countWords(plainText);

        EpisodeTranscript entity = transcriptRepository.findByEpisodeId(episode.getId())
                .orElseGet(EpisodeTranscript::new);
        entity.setEpisode(episode);
        entity.setSource(source != null && !source.isBlank() ? source : "UPLOAD");
        entity.setCuesJson(parserService.toCuesJson(parsed.cues()));
        entity.setPlainText(plainText);
        entity.setWordCount(wordCount);
        entity.setQualityStatus(qa.status());
        entity.setQualityReport(qualityGate.toReportJson(qa));
        entity.setUseAnyway(allowUseAnywayWhenFailed && !qa.passed());
        entity.setUploadedAt(LocalDateTime.now());
        return transcriptRepository.save(entity);
    }

    @Transactional(readOnly = true)
    public Optional<String> loadUsableTranscriptText(Long episodeId) {
        if (episodeId == null) {
            return Optional.empty();
        }
        return transcriptRepository.findByEpisodeId(episodeId)
                .filter(EpisodeTranscript::isUsableForGeneration)
                .map(EpisodeTranscript::getPlainText)
                .filter(text -> text != null && !text.isBlank());
    }

    private static int countWords(String text) {
        return (text == null || text.isBlank()) ? 0 : text.trim().split("\\s+").length;
    }
}
