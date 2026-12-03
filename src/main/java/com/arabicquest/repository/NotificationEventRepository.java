// Repository for querying, deduplicating, and marking admin NotificationEvent records as read.
package com.arabicquest.repository;

import com.arabicquest.model.NotificationEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface NotificationEventRepository extends JpaRepository<NotificationEvent, Long> {

    List<NotificationEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<NotificationEvent> findByReadAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    long countByReadAtIsNull();

    boolean existsByEventTypeAndStudentIdAndEpisodeId(String eventType, Long studentId, Long episodeId);

    boolean existsByEventTypeAndStudentIdAndCreatedAtAfter(String eventType, Long studentId, Instant since);

    @Modifying
    @Query("UPDATE NotificationEvent n SET n.readAt = :now WHERE n.readAt IS NULL")
    int markAllUnreadAsRead(@Param("now") Instant now);
}
