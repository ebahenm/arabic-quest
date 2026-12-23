package com.arabicquest.repository;

import com.arabicquest.model.Question;
import com.arabicquest.model.QuestionStatus;
import com.arabicquest.model.QuestionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface QuestionRepository extends JpaRepository<Question, Long> {

    @Query("SELECT DISTINCT q FROM Question q LEFT JOIN FETCH q.options WHERE q.quiz.episode.id = :episodeId ORDER BY q.questionOrder ASC, q.id ASC")
    List<Question> findByEpisodeIdWithOptions(@Param("episodeId") Long episodeId);

    @Query("SELECT q FROM Question q LEFT JOIN FETCH q.options JOIN FETCH q.quiz qz JOIN FETCH qz.episode WHERE q.id = :questionId")
    Optional<Question> findByIdWithQuizAndEpisode(@Param("questionId") Long questionId);

    long countByQuizEpisodeIdAndStatusAndActiveTrue(Long episodeId, QuestionStatus status);

    long countByQuizEpisodeIdAndActiveTrue(Long episodeId);

    long countByStatus(QuestionStatus status);

    List<Question> findByQuizEpisodeIdAndStatusAndActiveTrue(Long episodeId, QuestionStatus status);

    @Query("SELECT q FROM Question q JOIN FETCH q.quiz qz JOIN FETCH qz.episode e JOIN FETCH e.playlist " +
           "WHERE q.status = :status ORDER BY q.id ASC")
    List<Question> findByStatusWithEpisode(@Param("status") QuestionStatus status,
                                           org.springframework.data.domain.Pageable pageable);

    @Query("SELECT q.quiz.episode.id, COUNT(q) FROM Question q WHERE q.status = :status AND q.active = true GROUP BY q.quiz.episode.id")
    List<Object[]> countActiveByStatusGroupedByEpisode(@Param("status") QuestionStatus status);

    @Modifying
    @Query("UPDATE Question q SET q.active = true WHERE q.active IS NULL")
    int backfillNullActiveToTrue();

    @Modifying
    @Query("UPDATE Question q SET q.status = :defaultStatus WHERE q.status IS NULL")
    int backfillNullStatus(@Param("defaultStatus") QuestionStatus defaultStatus);

    @Modifying
    @Query("UPDATE Question q SET q.type = :defaultType WHERE q.type IS NULL")
    int backfillNullType(@Param("defaultType") QuestionType defaultType);

    @Modifying
    @Query("UPDATE Question q SET q.reportCount = 0 WHERE q.reportCount IS NULL")
    int backfillNullReportCount();
    @Query("SELECT e.id, e.episodeNumber, e.title, COUNT(q) FROM Question q JOIN q.quiz.episode e " +
           "WHERE q.status=:status GROUP BY e.id, e.episodeNumber, e.title ORDER BY e.id")
    List<Object[]> draftGroups(@Param("status") QuestionStatus status);

    @Query("SELECT DISTINCT q FROM Question q LEFT JOIN FETCH q.options " +
           "WHERE q.status=:status AND (:id IS NULL OR q.quiz.episode.id=:id)")
    List<Question> waitingDrafts(@Param("status") QuestionStatus status, @Param("id") Long id);
}
