// Student Journey endpoints: My Journey dashboard, weekly goal, post-pass recap, and private per-episode notes.
package com.arabicquest.controller;

import com.arabicquest.model.User;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.StudentJourneyService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/student")
@PreAuthorize("hasAnyRole('STUDENT', 'ADMIN')")
public class StudentJourneyController {

    private final StudentJourneyService journeyService;
    private final UserRepository userRepository;

    public StudentJourneyController(StudentJourneyService journeyService, UserRepository userRepository) {
        this.journeyService = journeyService;
        this.userRepository = userRepository;
    }

    @GetMapping("/journey")
    public ResponseEntity<Map<String, Object>> getJourney(Authentication auth) {
        return ResponseEntity.ok(journeyService.getJourney(requireUser(auth)));
    }

    @PutMapping("/journey/weekly-goal")
    public ResponseEntity<Map<String, Object>> updateWeeklyGoal(
            @RequestBody Map<String, Object> body, Authentication auth) {
        int target = body != null && body.get("weeklyGoalEpisodes") instanceof Number n ? n.intValue() : 3;
        return ResponseEntity.ok(journeyService.updateWeeklyGoal(requireUser(auth), target));
    }

    @GetMapping("/episodes/{episodeId}/recap")
    public ResponseEntity<Map<String, Object>> getEpisodeRecap(@PathVariable Long episodeId, Authentication auth) {
        return ResponseEntity.ok(journeyService.getEpisodeRecap(requireUser(auth), episodeId));
    }

    @GetMapping("/episodes/{episodeId}/notes")
    public ResponseEntity<Map<String, Object>> getEpisodeNote(@PathVariable Long episodeId, Authentication auth) {
        return ResponseEntity.ok(journeyService.getEpisodeNote(requireUser(auth), episodeId));
    }

    @PutMapping("/episodes/{episodeId}/notes")
    public ResponseEntity<Map<String, Object>> saveEpisodeNote(
            @PathVariable Long episodeId,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication auth) {
        String noteText = body != null && body.get("noteText") != null ? String.valueOf(body.get("noteText")) : "";
        return ResponseEntity.ok(journeyService.saveEpisodeNote(requireUser(auth), episodeId, noteText));
    }

    private User requireUser(Authentication auth) {
        return userRepository.findByUsername(auth.getName())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
