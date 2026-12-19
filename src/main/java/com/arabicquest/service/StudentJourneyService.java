// Builds student "My Journey" dashboard (continue card, course rings, timeline, streak, weekly goal, badges, favorites), post-pass recap, and private episode notes.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
public class StudentJourneyService {

    private record BadgeDef(String code, String title, String description, String icon) {}

    private static final List<BadgeDef> BADGE_CATALOG = List.of(
            new BadgeDef("FIRST_EPISODE", "First Step", "Pass your first episode", "🌱"),
            new BadgeDef("FIVE_PASSED", "Steady Learner", "Pass 5 episodes", "📘"),
            new BadgeDef("SEVEN_DAY_STREAK", "7-Day Streak", "Learn 7 days in a row", "🔥"),
            new BadgeDef("TWENTY_FIVE_PASSED", "Dedicated Seeker", "Pass 25 episodes", "🌟"),
            new BadgeDef("COURSE_COMPLETE", "Course Finisher", "Complete an entire course", "🏆")
    );

    private final PlaylistRepository playlistRepo;
    private final StudentCourseEnrollmentRepository enrollments;
    private final LibraryProgressRepository reading;
    private final EpisodeRepository episodeRepo;
    private final QuizAttemptRepository attemptRepo;
    private final WatchSessionRepository watchRepo;
    private final StudentFavoriteEpisodeRepository favoriteRepo;
    private final StudentGoalProfileRepository goalRepo;
    private final StudentBadgeAwardRepository badgeRepo;
    private final StudentEpisodeNoteRepository noteRepo;
    private final QuestionRepository questionRepo;

    public StudentJourneyService(
            PlaylistRepository playlistRepo, EpisodeRepository episodeRepo,
            QuizAttemptRepository attemptRepo, WatchSessionRepository watchRepo,
            StudentFavoriteEpisodeRepository favoriteRepo, StudentGoalProfileRepository goalRepo,
            StudentBadgeAwardRepository badgeRepo, StudentEpisodeNoteRepository noteRepo,
            QuestionRepository questionRepo, StudentCourseEnrollmentRepository enrollments,
            LibraryProgressRepository reading) {
        this.reading = reading;
        this.enrollments = enrollments;
        this.playlistRepo = playlistRepo;
        this.episodeRepo = episodeRepo;
        this.attemptRepo = attemptRepo;
        this.watchRepo = watchRepo;
        this.favoriteRepo = favoriteRepo;
        this.goalRepo = goalRepo;
        this.badgeRepo = badgeRepo;
        this.noteRepo = noteRepo;
        this.questionRepo = questionRepo;
    }

    @Transactional
    public Map<String, Object> getJourney(User student) {
        Long studentId = student.getId();
        Set<Long> visible = enrollments.visibleCourseIds(student.getUsername());
        List<Playlist> courses = playlistRepo.findAllById(visible).stream()
                .sorted(Comparator.comparing(Playlist::getId)).toList();
        List<Episode> allActive = episodeRepo.findAllNonArchivedOrderByCourseAndSortOrderAsc().stream()
                .filter(ep -> ep.isEnabled() && ep.getPlaylist() != null && visible.contains(ep.getPlaylist().getId()))
                .toList();
        Set<Long> episodeIds = new HashSet<>();
        allActive.forEach(ep -> episodeIds.add(ep.getId()));
        List<QuizAttempt> attempts = attemptRepo.findByStudentIdOrderByAttemptedAtDesc(studentId).stream()
                .filter(a -> episodeIds.contains(a.getEpisode().getId())).toList();
        Set<Long> passedIds = new HashSet<>();
        attempts.stream().filter(a -> Boolean.TRUE.equals(a.getPassed())).forEach(a -> passedIds.add(a.getEpisode().getId()));
        List<WatchSession> sessions = watchRepo.findByStudentIdWithEpisode(studentId).stream()
                .filter(ws -> episodeIds.contains(ws.getEpisode().getId())).toList();
        Set<Long> favoriteIds = favoriteRepo.findFavoriteEpisodeIdsByStudentId(studentId);

        // 1. Per-course progress rings
        Map<Long, List<Episode>> epsByCourse = new LinkedHashMap<>();
        for (Episode ep : allActive) {
            if (ep.getPlaylist() != null) {
                epsByCourse.computeIfAbsent(ep.getPlaylist().getId(), k -> new ArrayList<>()).add(ep);
            }
        }
        boolean anyCourseCompleted = false;
        List<Map<String, Object>> courseRings = new ArrayList<>();
        for (Playlist c : courses) {
            List<Episode> eps = epsByCourse.getOrDefault(c.getId(), List.of());
            long passed = eps.stream().filter(e -> passedIds.contains(e.getId())).count();
            int total = eps.size();
            int pct = total > 0 ? (int) Math.round((passed * 100.0) / total) : 0;
            if (total > 0 && passed >= total) anyCourseCompleted = true;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("courseId", c.getId());
            m.put("title", c.getTitle());
            m.put("passedCount", passed);
            m.put("totalCount", total);
            m.put("percent", pct);
            courseRings.add(m);
        }

        // 2. Continue Episode card (most recent unpassed WatchSession with saved position, else first unpassed episode)
        Map<String, Object> continueCard = null;
        WatchSession bestSession = sessions.stream()
                .filter(ws -> ws.getEpisode() != null && !passedIds.contains(ws.getEpisode().getId()) && ws.getLastPositionSeconds() > 0)
                .max(Comparator.comparing(ws -> ws.getLastHeartbeatAt() != null ? ws.getLastHeartbeatAt() : ws.getCreatedAt()))
                .orElse(null);
        if (bestSession != null) {
            Episode ep = bestSession.getEpisode();
            continueCard = buildContinueMap(ep, bestSession.getLastPositionSeconds());
        } else {
            for (Playlist c : courses) {
                Optional<Episode> nextEp = epsByCourse.getOrDefault(c.getId(), List.of()).stream()
                        .filter(e -> !passedIds.contains(e.getId())).findFirst();
                if (nextEp.isPresent()) {
                    continueCard = buildContinueMap(nextEp.get(), 0);
                    break;
                }
            }
        }

        // 3. Passed episodes timeline + weekly count + streak days
        Set<LocalDate> activeDates = new HashSet<>(reading.activeDays(studentId));
        LocalDate weekStart = LocalDate.now().minusDays(6);
        Set<Long> weeklyPassedEpIds = new HashSet<>();
        List<Map<String, Object>> passedTimeline = new ArrayList<>();
        Set<Long> seenPassed = new HashSet<>();
        for (QuizAttempt a : attempts) {
            if (a.getAttemptedAt() != null) activeDates.add(a.getAttemptedAt().toLocalDate());
            if (Boolean.TRUE.equals(a.getPassed()) && a.getEpisode() != null) {
                if (a.getAttemptedAt() != null && !a.getAttemptedAt().toLocalDate().isBefore(weekStart)) {
                    weeklyPassedEpIds.add(a.getEpisode().getId());
                }
                if (seenPassed.add(a.getEpisode().getId()) && passedTimeline.size() < 20) {
                    Episode ep = a.getEpisode();
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("episodeId", ep.getId());
                    item.put("episodeNumber", ep.getEpisodeNumber());
                    item.put("title", ep.getTitle());
                    item.put("courseTitle", ep.getPlaylist() != null ? ep.getPlaylist().getTitle() : "");
                    item.put("passedAt", a.getAttemptedAt() != null ? a.getAttemptedAt().toString() : "");
                    passedTimeline.add(item);
                }
            }
        }
        for (WatchSession ws : sessions) {
            if (ws.getLastHeartbeatAt() != null) activeDates.add(ws.getLastHeartbeatAt().toLocalDate());
        }
        int streakDays = computeStreak(activeDates);

        // 4. Weekly goal & cosmetic badges
        StudentGoalProfile goal = goalRepo.findByStudentId(studentId).orElseGet(() -> goalRepo.save(new StudentGoalProfile(studentId)));
        List<Map<String, Object>> badges = evaluateAndListBadges(studentId, passedIds.size(), streakDays, anyCourseCompleted);

        // 5. Favorites
        List<Map<String, Object>> favorites = allActive.stream()
                .filter(ep -> favoriteIds.contains(ep.getId()))
                .map(ep -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("episodeId", ep.getId());
                    m.put("episodeNumber", ep.getEpisodeNumber());
                    m.put("title", ep.getTitle());
                    m.put("courseId", ep.getPlaylist() != null ? ep.getPlaylist().getId() : null);
                    m.put("courseTitle", ep.getPlaylist() != null ? ep.getPlaylist().getTitle() : "");
                    m.put("passed", passedIds.contains(ep.getId()));
                    return m;
                }).toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("continueEpisode", continueCard);
        out.put("courses", courseRings);
        out.put("passedTimeline", passedTimeline);
        out.put("totalPassed", passedIds.size());
        out.put("streakDays", streakDays);
        out.put("weeklyGoalEpisodes", goal.getWeeklyGoalEpisodes());
        out.put("weeklyPassedCount", weeklyPassedEpIds.size());
        out.put("badges", badges);
        out.put("favorites", favorites);
        return out;
    }

    @Transactional
    public Map<String, Object> updateWeeklyGoal(User student, int target) {
        int clamped = Math.max(1, Math.min(21, target));
        StudentGoalProfile profile = goalRepo.findByStudentId(student.getId())
                .orElseGet(() -> new StudentGoalProfile(student.getId()));
        profile.setWeeklyGoalEpisodes(clamped);
        profile.setUpdatedAt(Instant.now());
        goalRepo.save(profile);
        return Map.of("weeklyGoalEpisodes", clamped, "saved", true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getEpisodeRecap(User student, Long episodeId) {
        boolean passed = attemptRepo.existsByStudentIdAndEpisodeIdAndPassedTrue(student.getId(), episodeId);
        if (!passed) {
            return Map.of("episodeId", episodeId, "unlocked", false, "points", List.of());
        }
        List<Question> approved = questionRepo.findByQuizEpisodeIdAndStatusAndActiveTrue(episodeId, QuestionStatus.APPROVED);
        List<Map<String, Object>> points = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Question q : approved) {
            if (points.size() >= 6) break;
            String ev = q.getEvidence();
            if (ev != null && !ev.isBlank() && seen.add(ev.trim())) {
                Map<String, Object> pt = new LinkedHashMap<>();
                pt.put("takeaway", ev.trim());
                Integer ts = q.getEvidenceTimestamp();
                pt.put("timestampSeconds", ts);
                pt.put("timestampFormatted", ts != null && ts >= 0 ? String.format("%d:%02d", ts / 60, ts % 60) : null);
                points.add(pt);
            }
        }
        return Map.of("episodeId", episodeId, "unlocked", true, "points", points);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getEpisodeNote(User student, Long episodeId) {
        String text = noteRepo.findByStudentIdAndEpisodeId(student.getId(), episodeId)
                .map(StudentEpisodeNote::getNoteText).orElse("");
        return Map.of("episodeId", episodeId, "noteText", text);
    }

    @Transactional
    public Map<String, Object> saveEpisodeNote(User student, Long episodeId, String noteText) {
        if (!episodeRepo.existsById(episodeId)) throw new IllegalArgumentException("Episode not found");
        StudentEpisodeNote note = noteRepo.findByStudentIdAndEpisodeId(student.getId(), episodeId)
                .orElseGet(() -> new StudentEpisodeNote(student.getId(), episodeId));
        String cleaned = noteText == null ? "" : noteText.trim();
        if (cleaned.length() > 4000) cleaned = cleaned.substring(0, 4000);
        note.setNoteText(cleaned);
        note.setUpdatedAt(Instant.now());
        noteRepo.save(note);
        return Map.of("episodeId", episodeId, "noteText", note.getNoteText(), "saved", true);
    }

    private Map<String, Object> buildContinueMap(Episode ep, int resumeSeconds) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("episodeId", ep.getId());
        m.put("episodeNumber", ep.getEpisodeNumber());
        m.put("title", ep.getTitle());
        m.put("courseId", ep.getPlaylist() != null ? ep.getPlaylist().getId() : null);
        m.put("courseTitle", ep.getPlaylist() != null ? ep.getPlaylist().getTitle() : "");
        m.put("resumeSeconds", Math.max(0, resumeSeconds));
        return m;
    }

    private int computeStreak(Set<LocalDate> activeDates) {
        LocalDate cursor = LocalDate.now();
        if (!activeDates.contains(cursor)) cursor = cursor.minusDays(1);
        int streak = 0;
        while (activeDates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    private List<Map<String, Object>> evaluateAndListBadges(Long studentId, int totalPassed, int streakDays, boolean courseDone) {
        Map<String, Boolean> qualifies = Map.of(
                "FIRST_EPISODE", totalPassed >= 1,
                "FIVE_PASSED", totalPassed >= 5,
                "SEVEN_DAY_STREAK", streakDays >= 7,
                "TWENTY_FIVE_PASSED", totalPassed >= 25,
                "COURSE_COMPLETE", courseDone
        );
        Map<String, Instant> existing = new HashMap<>();
        for (StudentBadgeAward b : badgeRepo.findByStudentIdOrderByAwardedAtAsc(studentId)) {
            existing.put(b.getBadgeCode(), b.getAwardedAt());
        }
        for (Map.Entry<String, Boolean> e : qualifies.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue()) && !existing.containsKey(e.getKey())) {
                StudentBadgeAward saved = badgeRepo.save(new StudentBadgeAward(studentId, e.getKey()));
                existing.put(saved.getBadgeCode(), saved.getAwardedAt());
            }
        }
        return BADGE_CATALOG.stream().map(def -> {
            Instant awarded = existing.get(def.code());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", def.code());
            m.put("title", def.title());
            m.put("description", def.description());
            m.put("icon", def.icon());
            m.put("earned", awarded != null);
            m.put("awardedAt", awarded != null ? awarded.toString() : null);
            return m;
        }).toList();
    }
}
