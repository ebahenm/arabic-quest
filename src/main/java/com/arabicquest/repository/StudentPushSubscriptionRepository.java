// Repository for managing student browser Web Push subscriptions and 404/410 endpoint cleanup.
package com.arabicquest.repository;

import com.arabicquest.model.StudentPushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface StudentPushSubscriptionRepository extends JpaRepository<StudentPushSubscription, Long> {

    List<StudentPushSubscription> findByStudentId(Long studentId);

    Optional<StudentPushSubscription> findByEndpoint(String endpoint);

    boolean existsByStudentId(Long studentId);

    @Transactional
    void deleteByEndpoint(String endpoint);

    @Transactional
    void deleteByStudentId(Long studentId);
}
