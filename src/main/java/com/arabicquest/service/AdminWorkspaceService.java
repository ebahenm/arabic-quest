// Aggregates Admin Console home dashboard, global search, Student 360, private student notes, and runtime settings.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class AdminWorkspaceService {

    private final OpenAnswerSubmissionRepository openAnswerRepo;
    private final QuestionRepository questionRepo;
    private final OpenQuestionRepository openQuestionRepo;
    private final GenerationJobRepository jobRepo;
    private final UserRepository userRepo;
    private final EpisodeRepository episodeRepo;
    private final QuizAttemptRepository attemptRepo;
    private final PayoutRepository payoutRepo;
    private final BalanceAdjustmentRepository adjustmentRepo;
    private final StudentAdminNoteRepository adminNoteRepo;
    private final DatabaseAvailabilityService dbAvailability;
    private final AiUsageGuard aiUsageGuard;
    private final AutoQuizGenerationService autoQuizService;
    private final RuntimeSettingsService runtimeSettingsService;
    private final NotificationService notificationService;

    @Autowired(required = false) private ClaudeClient claudeClient;
    @Autowired(required = false) private DeepSeekClient deepSeekClient;
    @Autowired(required = false) private AiQuizService aiQuizService;

    public AdminWorkspaceService(
            OpenAnswerSubmissionRepository openAnswerRepo, QuestionRepository questionRepo,
            OpenQuestionRepository openQuestionRepo, GenerationJobRepository jobRepo,
            UserRepository userRepo, EpisodeRepository episodeRepo,
            QuizAttemptRepository attemptRepo, PayoutRepository payoutRepo,
            BalanceAdjustmentRepository adjustmentRepo, StudentAdminNoteRepository adminNoteRepo,
            DatabaseAvailabilityService dbAvailability, AiUsageGuard aiUsageGuard,
            AutoQuizGenerationService autoQuizService, RuntimeSettingsService runtimeSettingsService,
            NotificationService notificationService) {
        this.openAnswerRepo = openAnswerRepo;
        this.questionRepo = questionRepo;
        this.openQuestionRepo = openQuestionRepo;
        this.jobRepo = jobRepo;
        this.userRepo = userRepo;
        this.episodeRepo = episodeRepo;
        this.attemptRepo = attemptRepo;
        this.payoutRepo = payoutRepo;
        this.adjustmentRepo = adjustmentRepo;
        this.adminNoteRepo = adminNoteRepo;
        this.dbAvailability = dbAvailability;
        this.aiUsageGuard = aiUsageGuard;
        this.autoQuizService = autoQuizService;
        this.runtimeSettingsService = runtimeSettingsService;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getHomeDashboard() {
        long unreadWritten = openAnswerRepo.countUnread();
        long draftMcq = questionRepo.countByStatus(QuestionStatus.DRAFT);
        long draftOpen = openQuestionRepo.countByStatus(QuestionStatus.DRAFT);
        long failedJobs24h = jobRepo.countByStatusAndStageNotAndCompletedAtAfter(
                "FAILED", "CANCELLED", LocalDateTime.now().minusHours(24));
        int inactiveDays = Math.max(1, notificationService.getOrCreateSettings().getInactiveDaysThreshold());
        long inactiveStudents = userRepo.countInactiveStudents(Role.ROLE_STUDENT, LocalDateTime.now().minusDays(inactiveDays));
        Map<String, Object> usage = aiUsageGuard.getDailyUsageSnapshot();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("unreadWrittenAnswers", unreadWritten);
        out.put("draftMcqCount", draftMcq);
        out.put("draftOpenCount", draftOpen);
        out.put("draftTotalCount", draftMcq + draftOpen);
        out.put("failedJobs24h", failedJobs24h);
        out.put("inactiveStudents", inactiveStudents);
        out.put("inactiveDaysThreshold", inactiveDays);
        out.put("dbAvailable", dbAvailability.isAvailable());
        out.put("dbStatus", dbAvailability.isAvailable() ? "Healthy" : "Reconnecting");
        out.put("aiTotalCalls", usage.getOrDefault("totalCalls", 0));
        out.put("aiDailyCallCap", usage.getOrDefault("dailyCallCap", aiUsageGuard.getDailyCallCap()));
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> globalSearch(String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return Map.of("students", List.of(), "episodes", List.of());
        String like = "%" + q + "%";
        List<Map<String, Object>> students = userRepo.searchByRole(Role.ROLE_STUDENT, like, PageRequest.of(0, 10))
                .stream().map(u -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", u.getId());
                    m.put("username", u.getUsername());
                    m.put("fullName", u.getFullName());
                    m.put("enabled", u.isEnabled());
                    return m;
                }).toList();
        List<Map<String, Object>> episodes = episodeRepo.searchActiveByTitle(like, PageRequest.of(0, 10))
                .stream().map(ep -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", ep.getId());
                    m.put("episodeNumber", ep.getEpisodeNumber());
                    m.put("title", ep.getTitle());
                    m.put("courseId", ep.getPlaylist() != null ? ep.getPlaylist().getId() : null);
                    m.put("courseTitle", ep.getPlaylist() != null ? ep.getPlaylist().getTitle() : "");
                    return m;
                }).toList();
        return Map.of("students", students, "episodes", episodes);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getStudent360(Long studentId) {
        User student = userRepo.findById(studentId)
                .filter(u -> u.getRole() == Role.ROLE_STUDENT)
                .orElseThrow(() -> new IllegalArgumentException("Student not found"));
        BigDecimal earned = Optional.ofNullable(attemptRepo.calculateTotalEarnedByStudent(studentId)).orElse(BigDecimal.ZERO);
        BigDecimal adjustments = Optional.ofNullable(adjustmentRepo.calculateTotalAdjustmentsByStudent(studentId)).orElse(BigDecimal.ZERO);
        BigDecimal paid = Optional.ofNullable(payoutRepo.calculateTotalPaidToStudent(studentId)).orElse(BigDecimal.ZERO);
        BigDecimal totalEarned = earned.add(adjustments);
        BigDecimal net = totalEarned.subtract(paid);
        BigDecimal owed = net.compareTo(BigDecimal.ZERO) > 0 ? net : BigDecimal.ZERO;
        BigDecimal prepaid = net.compareTo(BigDecimal.ZERO) < 0 ? net.abs() : BigDecimal.ZERO;
        Set<Long> passedIds = attemptRepo.findPassedEpisodeIdsByStudentId(studentId);
        List<QuizAttempt> attempts = attemptRepo.findByStudentIdOrderByAttemptedAtDesc(studentId);
        List<Payout> payouts = payoutRepo.findByStudentIdOrderByCreatedAtDesc(studentId);
        List<BalanceAdjustment> adjList = adjustmentRepo.findByStudentIdOrderByTimestampDesc(studentId);

        List<Map<String, Object>> timeline = new ArrayList<>();
        LocalDateTime latestActivity = student.getLastLoginAt();
        for (int i = 0; i < Math.min(12, attempts.size()); i++) {
            QuizAttempt a = attempts.get(i);
            if (latestActivity == null || (a.getAttemptedAt() != null && a.getAttemptedAt().isAfter(latestActivity))) {
                latestActivity = a.getAttemptedAt();
            }
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("type", Boolean.TRUE.equals(a.getPassed()) ? "QUIZ_PASS" : "QUIZ_FAIL");
            ev.put("timestamp", a.getAttemptedAt() != null ? a.getAttemptedAt().toString() : "");
            ev.put("summary", (Boolean.TRUE.equals(a.getPassed()) ? "Passed " : "Attempted ")
                    + (a.getEpisode() != null ? "Ep " + a.getEpisode().getEpisodeNumber() + " — " + a.getEpisode().getTitle() : "Episode")
                    + " (" + Math.round(Optional.ofNullable(a.getScorePercentage()).orElse(0.0)) + "%)");
            timeline.add(ev);
        }
        for (int i = 0; i < Math.min(6, payouts.size()); i++) {
            Payout p = payouts.get(i);
            LocalDateTime ts = p.getPaidAt() != null ? p.getPaidAt() : p.getCreatedAt();
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("type", p.isVoided() ? "PAYOUT_VOID" : "PAYOUT");
            ev.put("timestamp", ts != null ? ts.toString() : "");
            ev.put("summary", (p.isVoided() ? "Voided payout $" : "Paid $") + p.getAmount()
                    + (p.getNote() != null && !p.getNote().isBlank() ? " — " + p.getNote() : ""));
            timeline.add(ev);
        }
        for (int i = 0; i < Math.min(4, adjList.size()); i++) {
            BalanceAdjustment b = adjList.get(i);
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("type", "ADJUSTMENT");
            ev.put("timestamp", b.getTimestamp() != null ? b.getTimestamp().toString() : "");
            ev.put("summary", "Adjustment $" + b.getAmount() + (b.getNote() != null ? " — " + b.getNote() : ""));
            timeline.add(ev);
        }
        timeline.sort((a, b) -> String.valueOf(b.get("timestamp")).compareTo(String.valueOf(a.get("timestamp"))));
        if (timeline.size() > 15) timeline = timeline.subList(0, 15);

        String note = adminNoteRepo.findByStudentId(studentId).map(StudentAdminNote::getNoteText).orElse("");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("studentId", student.getId());
        out.put("username", student.getUsername());
        out.put("fullName", student.getFullName());
        out.put("enabled", student.isEnabled());
        out.put("earned", totalEarned);
        out.put("paid", paid);
        out.put("owed", owed);
        out.put("prepaid", prepaid);
        out.put("episodesPassed", passedIds.size());
        out.put("lastActivityAt", latestActivity != null ? latestActivity.toString() : null);
        out.put("adminNote", note);
        out.put("timeline", timeline);
        return out;
    }

    @Transactional
    public Map<String, Object> saveStudentAdminNote(Long studentId, String noteText, String adminUsername) {
        if (!userRepo.existsById(studentId)) throw new IllegalArgumentException("Student not found");
        StudentAdminNote entity = adminNoteRepo.findByStudentId(studentId).orElseGet(() -> new StudentAdminNote(studentId));
        String cleaned = noteText == null ? "" : noteText.trim();
        if (cleaned.length() > 4000) cleaned = cleaned.substring(0, 4000);
        entity.setNoteText(cleaned);
        entity.setUpdatedBy(adminUsername);
        entity.setUpdatedAt(java.time.Instant.now());
        adminNoteRepo.save(entity);
        return Map.of("studentId", studentId, "adminNote", entity.getNoteText(), "saved", true);
    }

    public Map<String, Object> getRuntimeSettingsView() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("toggles", runtimeSettingsService.getToggles());
        Map<String, Object> ro = new LinkedHashMap<>();
        ro.put("dailyCallCap", aiUsageGuard.getDailyCallCap());
        ro.put("claudeConfigured", claudeClient != null && claudeClient.isConfigured());
        ro.put("deepseekConfigured", deepSeekClient != null && deepSeekClient.isConfigured());
        ro.put("geminiConfigured", aiQuizService != null && aiQuizService.isAiConfigured());
        ro.put("autoGenerateEffective", autoQuizService.isAutoGenerateEnabled());
        out.put("readOnlyConfig", ro);
        return out;
    }

    public Map<String, Object> updateRuntimeSettings(Boolean autoGen, Boolean reminders) {
        return Map.of("toggles", runtimeSettingsService.updateToggles(autoGen, reminders));
    }
}
