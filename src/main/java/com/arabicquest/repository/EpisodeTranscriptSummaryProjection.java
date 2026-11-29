// Lightweight projection of EpisodeTranscript metadata that avoids loading cues_json, plain_text, and quality_report.
package com.arabicquest.repository;

import java.time.LocalDateTime;

public interface EpisodeTranscriptSummaryProjection {
    Long getId();
    Long getEpisodeId();
    String getSource();
    Integer getWordCount();
    String getQualityStatus();
    Boolean getUseAnyway();
    String getSourceUrl();
    LocalDateTime getUploadedAt();

    default int safeWordCount() {
        Integer wc = getWordCount();
        return wc == null ? 0 : wc;
    }

    default boolean isUseAnywayEnabled() {
        return Boolean.TRUE.equals(getUseAnyway());
    }

    default boolean isUsableForGeneration() {
        return "PASS".equalsIgnoreCase(getQualityStatus()) || isUseAnywayEnabled();
    }

    default boolean isTextSource() {
        return "TEXT_SOURCE".equalsIgnoreCase(getSource());
    }
}
