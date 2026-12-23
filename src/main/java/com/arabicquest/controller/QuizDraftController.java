// Restrict the paginated review inbox and bulk approval to administrators.
package com.arabicquest.controller;

import com.arabicquest.service.QuizDraftService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/quiz-drafts")
@PreAuthorize("hasRole('ADMIN')")
public class QuizDraftController {
    private final QuizDraftService service;
    public QuizDraftController(QuizDraftService service) { this.service = service; }

    @GetMapping
    public QuizDraftService.Inbox inbox(@RequestParam(defaultValue = "0") int page) {
        return service.inbox(page);
    }

    @PostMapping("/approve")
    public QuizDraftService.Approval approve(@RequestParam(required = false) Long episodeId) {
        return service.approve(episodeId);
    }
}
