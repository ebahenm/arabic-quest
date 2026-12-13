package com.arabicquest.repository;

import com.arabicquest.model.CaptionRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface CaptionRequestRepository extends JpaRepository<CaptionRequest, Long> {

    long countByStudentIdAndCreatedAtAfter(Long studentId, LocalDateTime since);

    @Query("""
            SELECT cr.id, cr.student.id, cr.student.username, cr.student.fullName,
                   cr.episode.id, cr.episode.episodeNumber, cr.episode.title,
                   cr.episode.playlist.id, cr.episode.playlist.title, cr.createdAt
            FROM CaptionRequest cr
            ORDER BY cr.createdAt DESC, cr.id DESC
            """)
    List<Object[]> findRecentSummaryRows(Pageable pageable);

    @Query("""
            SELECT cr.episode.id, COUNT(cr)
            FROM CaptionRequest cr
            WHERE cr.episode.id IN :episodeIds
            GROUP BY cr.episode.id
            """)
    List<Object[]> countGroupedByEpisodeIds(@Param("episodeIds") List<Long> episodeIds);
}
