// Lightweight projection row for the quiz-generation status board (no episode/quiz entity loading).
package com.arabicquest.repository;

import java.time.LocalDateTime;

public interface GenerationJobBoardRow {
    Long getId();
    Long getEpisodeId();
    Long getCourseId();
    String getEpisodeTitle();
    Integer getEpisodeNumber();
    String getStatus();
    String getStage();
    Integer getProgress();
    String getSanitizedError();
    LocalDateTime getCreatedAt();
    LocalDateTime getUpdatedAt();
}
