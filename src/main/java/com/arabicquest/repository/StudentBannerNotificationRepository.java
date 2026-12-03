// Repository for student in-app fallback notification banners.
package com.arabicquest.repository;

import com.arabicquest.model.StudentBannerNotification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface StudentBannerNotificationRepository extends JpaRepository<StudentBannerNotification, Long> {

    List<StudentBannerNotification> findByStudentIdAndDismissedAtIsNullOrderByCreatedAtDesc(Long studentId, Pageable pageable);

    boolean existsByStudentIdAndEventTypeAndEpisodeId(Long studentId, String eventType, Long episodeId);

    @Transactional
    void deleteByStudentId(Long studentId);
}
