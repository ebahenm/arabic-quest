// Resolve student course visibility and look up the owning course of protected resources.
package com.arabicquest.repository;

import com.arabicquest.model.StudentCourseEnrollment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.*;

public interface StudentCourseEnrollmentRepository extends JpaRepository<StudentCourseEnrollment, Long> {
    List<StudentCourseEnrollment> findByStudentId(Long studentId);

    @Query("""
        select u.id from User u where u.username = :username and
        (u.courseSelectionSaved = true or exists (select a.id from StudentCourseEnrollment a where a.student = u))
        """)
    Optional<Long> restrictedStudent(String username);

    @Query("""
        select p.id from Playlist p, User u
        where u.username = :username and p.published = true and coalesce(p.archived, false) = false
          and ((coalesce(u.courseSelectionSaved, false) = false
                and not exists (select a.id from StudentCourseEnrollment a where a.student = u))
               or exists (select a.id from StudentCourseEnrollment a where a.student = u and a.course = p))
        """)
    Set<Long> visibleCourseIds(String username);

    // Keep the original episode rules for accounts that have never saved a selection.
    @Query("""
        select count(u) > 0 from User u where (u.username = :username or u.id = :studentId)
          and (u.courseSelectionSaved = true or exists (select r.id from StudentCourseEnrollment r where r.student = u))
          and not exists (
              select a.id from StudentCourseEnrollment a, Episode e
              where a.student = u and e.id = :episodeId and e.playlist = a.course
                and a.course.published = true and coalesce(a.course.archived, false) = false
                and coalesce(e.archived, false) = false and coalesce(e.enabled, true) = true
          )
        """)
    boolean episodeExcluded(String username, Long studentId, Long episodeId);

    @Query("select q.quiz.episode.id from Question q where q.id = :questionId")
    Optional<Long> episodeForQuestion(Long questionId);

    @Query("select s.episode.id from QuizAttemptSession s where s.id = :sessionId")
    Optional<Long> episodeForSession(UUID sessionId);

    @Query("""
        select e.playlist.id, count(e) from Episode e
        where coalesce(e.archived, false) = false and coalesce(e.enabled, true) = true
        group by e.playlist.id
        """)
    List<Object[]> activeCounts();
}
