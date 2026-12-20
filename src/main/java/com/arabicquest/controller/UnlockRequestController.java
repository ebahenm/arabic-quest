// Expose student-owned requests and teacher review endpoints using authenticated identities.
package com.arabicquest.controller;

import com.arabicquest.repository.UnlockRequestRepository.Pending;
import com.arabicquest.service.UnlockRequestService;
import com.arabicquest.service.UnlockRequestService.Result;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
public class UnlockRequestController {
    private final UnlockRequestService service;

    public UnlockRequestController(UnlockRequestService service) { this.service = service; }

    @GetMapping("/api/student/episodes/{episodeId}/unlock-request")
    @PreAuthorize("hasRole('STUDENT')")
    public Result status(Authentication auth, @PathVariable long episodeId) {
        return service.status(auth.getName(), episodeId);
    }

    @PostMapping("/api/student/episodes/{episodeId}/unlock-request")
    @PreAuthorize("hasRole('STUDENT')")
    public Result submit(Authentication auth, @PathVariable long episodeId) {
        return service.submit(auth.getName(), episodeId);
    }

    @GetMapping("/api/admin/unlock-requests")
    @PreAuthorize("hasRole('ADMIN')")
    public List<Pending> pending() { return service.pending(); }

    @PostMapping("/api/admin/unlock-requests/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public void approve(Authentication auth, @PathVariable long id) {
        service.review(id, auth.getName(), true);
    }

    @PostMapping("/api/admin/unlock-requests/{id}/dismiss")
    @PreAuthorize("hasRole('ADMIN')")
    public void dismiss(Authentication auth, @PathVariable long id) {
        service.review(id, auth.getName(), false);
    }
}
