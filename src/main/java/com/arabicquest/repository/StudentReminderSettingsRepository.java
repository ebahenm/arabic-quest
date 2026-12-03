// Repository for per-student daily reminder settings, schedule, quiet hours, and restart-safe lastReminderAt tracking.
package com.arabicquest.repository;

import com.arabicquest.model.StudentReminderSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
public interface StudentReminderSettingsRepository extends JpaRepository<StudentReminderSettings, Long> {

    Optional<StudentReminderSettings> findByStudentId(Long studentId);

    @Transactional
    void deleteByStudentId(Long studentId);
}
