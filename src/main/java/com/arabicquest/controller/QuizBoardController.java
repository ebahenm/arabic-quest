// Let administrators hide finished jobs without deleting generation or question history.
package com.arabicquest.controller;

import com.arabicquest.service.AdminReviewQueueService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
public class QuizBoardController {
    private final AdminReviewQueueService queue;

    public QuizBoardController(AdminReviewQueueService queue) {
        this.queue = queue;
    }

    @PostMapping("/api/admin/workspace/generation-queue/board/clear-finished")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> clearFinished() {
        return Map.of("hidden", queue.clearFinished());
    }
}
