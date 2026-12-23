package com.arabicquest.repository;

import com.arabicquest.model.OpenQuestion;
import com.arabicquest.model.QuestionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OpenQuestionRepository extends JpaRepository<OpenQuestion, Long> {
    List<OpenQuestion> findByEpisodeIdOrderByIdAsc(Long episodeId);
    List<OpenQuestion> findByEpisodeIdAndStatusAndActiveTrueOrderByIdAsc(Long episodeId, QuestionStatus status);
    long countByEpisodeIdAndStatusAndActiveTrue(Long episodeId, QuestionStatus status);

    long countByStatus(QuestionStatus status);

    @Query("SELECT oq FROM OpenQuestion oq JOIN FETCH oq.episode e JOIN FETCH e.playlist " +
           "WHERE oq.status = :status ORDER BY oq.id ASC")
    List<OpenQuestion> findByStatusWithEpisode(@Param("status") QuestionStatus status,
                                               org.springframework.data.domain.Pageable pageable);
    void deleteByEpisodeId(Long episodeId);

    @Query("SELECT oq.episode.id, COUNT(oq) FROM OpenQuestion oq WHERE oq.status = :status AND oq.active = true GROUP BY oq.episode.id")
    List<Object[]> countActiveByStatusGroupedByEpisode(@Param("status") QuestionStatus status);
    @Query("SELECT e.id, e.episodeNumber, e.title, COUNT(q) FROM OpenQuestion q JOIN q.episode e " +
           "WHERE q.status=:status GROUP BY e.id, e.episodeNumber, e.title ORDER BY e.id")
    List<Object[]> draftGroups(@Param("status") QuestionStatus status);

    @Query("SELECT DISTINCT q FROM OpenQuestion q " +
           "WHERE q.status=:status AND (:id IS NULL OR q.episode.id=:id)")
    List<OpenQuestion> waitingDrafts(@Param("status") QuestionStatus status, @Param("id") Long id);
}
