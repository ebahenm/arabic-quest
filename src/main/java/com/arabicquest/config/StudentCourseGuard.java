// Check Spring's resolved student path variables before any episode handler reads or writes data.
package com.arabicquest.config;

import com.arabicquest.service.StudentCourseAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import java.util.Map;

@Configuration
public class StudentCourseGuard implements WebMvcConfigurer, HandlerInterceptor {
    private final StudentCourseAccess access;

    public StudentCourseGuard(StudentCourseAccess access) {
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/student/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map<?, ?> path)) return true;
        Long course = id(path.get("courseId"));
        Long episode = id(path.get("episodeId"));
        Long question = id(path.get("questionId"));
        if (course != null || episode != null || question != null) {
            if (request.getUserPrincipal() == null) throw new SecurityException("Authentication required.");
            access.checkResource(request.getUserPrincipal().getName(), course, episode, question);
        }
        return true;
    }

    private Long id(Object value) {
        return value == null ? null : Long.valueOf(value.toString());
    }
}
