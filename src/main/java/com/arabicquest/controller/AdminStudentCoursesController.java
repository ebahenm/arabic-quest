// Allow administrators to inspect and save a student's complete course selection.
package com.arabicquest.controller;

import com.arabicquest.service.StudentEnrollmentService;
import com.arabicquest.service.StudentEnrollmentService.CourseChoice;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/admin/students/{studentId}/courses")
@PreAuthorize("hasRole('ADMIN')")
public class AdminStudentCoursesController {
    public record Selection(@NotNull Set<@NotNull @Positive Long> courseIds) {}
    private final StudentEnrollmentService enrollment;

    public AdminStudentCoursesController(StudentEnrollmentService enrollment) {
        this.enrollment = enrollment;
    }

    @GetMapping
    public List<CourseChoice> list(@PathVariable Long studentId) {
        return enrollment.list(studentId);
    }

    @PutMapping
    public List<CourseChoice> save(@PathVariable Long studentId, @Valid @RequestBody Selection selection) {
        return enrollment.replace(studentId, selection.courseIds());
    }
}
