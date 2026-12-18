// Validate student course choices and replace only the enrollment rows that changed.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class StudentEnrollmentService {
    public record CourseChoice(Long id, String title, long episodeCount, boolean published,
                               boolean archived, boolean assigned, boolean inherited) {}

    private final UserRepository users;
    private final PlaylistRepository courses;
    private final StudentCourseEnrollmentRepository enrollments;

    public StudentEnrollmentService(UserRepository users, PlaylistRepository courses,
                                    StudentCourseEnrollmentRepository enrollments) {
        this.users = users;
        this.courses = courses;
        this.enrollments = enrollments;
    }

    @Transactional(readOnly = true)
    public List<CourseChoice> list(Long studentId) {
        return choices(requireStudent(users.findById(studentId)));
    }

    @Transactional
    public List<CourseChoice> replace(Long studentId, Set<Long> courseIds) {
        User student = requireStudent(users.findByIdForUpdate(studentId));
        List<Playlist> requested = courses.findAllById(courseIds);
        if (requested.size() != courseIds.size()) throw new IllegalArgumentException("Unknown course ID.");

        Set<Long> missing = new HashSet<>(courseIds);
        for (StudentCourseEnrollment row : enrollments.findByStudentId(studentId)) {
            if (!missing.remove(row.getCourse().getId())) enrollments.delete(row);
        }
        for (Playlist course : requested) {
            if (missing.contains(course.getId())) enrollments.save(new StudentCourseEnrollment(student, course));
        }
        // An explicit empty list must remain empty, even after new courses are published.
        student.markCourseSelectionSaved();
        enrollments.flush();
        return choices(student);
    }

    private User requireStudent(Optional<User> account) {
        return account.filter(user -> user.getRole() == Role.ROLE_STUDENT)
                .orElseThrow(() -> new IllegalArgumentException("Select a student account."));
    }

    private List<CourseChoice> choices(User student) {
        Set<Long> selected = enrollments.findByStudentId(student.getId()).stream()
                .map(row -> row.getCourse().getId()).collect(Collectors.toSet());
        boolean inherited = !student.isCourseSelectionSaved() && selected.isEmpty();
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : enrollments.activeCounts()) counts.put((Long) row[0], (Long) row[1]);
        return courses.findAllOrderBySortOrderAsc().stream().map(course -> {
            boolean active = course.isPublished() && !course.isArchived();
            return new CourseChoice(course.getId(), course.getTitle(), counts.getOrDefault(course.getId(), 0L),
                    course.isPublished(), course.isArchived(), inherited ? active : selected.contains(course.getId()), inherited);
        }).toList();
    }
}
