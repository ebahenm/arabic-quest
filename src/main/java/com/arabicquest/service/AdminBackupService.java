// Builds full admin backups in JSON and CSV formats (students, progress, rewards, payouts, adjustments, questions, episodes; zero password hashes or transcripts).
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
public class AdminBackupService {

    public static final String RESTORE_NOTE =
            "Restore instructions: Keep this backup in a secure private folder. " +
            "Question banks and episodes can be restored via Admin -> Question Bank -> Import JSON, " +
            "and student ledger rows (students, watch progress, rewards, payouts, adjustments) provide an auditable snapshot for Neon point-in-time recovery or SQL table import. " +
            "Password hashes, JWT secrets, and episode transcripts are intentionally excluded for security and size.";

    private final PlaylistRepository playlistRepository;
    private final EpisodeRepository episodeRepository;
    private final UserRepository userRepository;
    private final WatchSessionRepository watchSessionRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final OpenAnswerSubmissionRepository openAnswerSubmissionRepository;
    private final EpisodeRewardClaimRepository episodeRewardClaimRepository;
    private final PlaylistBonusClaimRepository playlistBonusClaimRepository;
    private final PayoutRepository payoutRepository;
    private final BalanceAdjustmentRepository balanceAdjustmentRepository;
    private final QuestionRepository questionRepository;
    private final OpenQuestionRepository openQuestionRepository;
    private final ObjectMapper prettyMapper;

    public AdminBackupService(
            PlaylistRepository playlistRepository,
            EpisodeRepository episodeRepository,
            UserRepository userRepository,
            WatchSessionRepository watchSessionRepository,
            QuizAttemptRepository quizAttemptRepository,
            OpenAnswerSubmissionRepository openAnswerSubmissionRepository,
            EpisodeRewardClaimRepository episodeRewardClaimRepository,
            PlaylistBonusClaimRepository playlistBonusClaimRepository,
            PayoutRepository payoutRepository,
            BalanceAdjustmentRepository balanceAdjustmentRepository,
            QuestionRepository questionRepository,
            OpenQuestionRepository openQuestionRepository,
            ObjectMapper objectMapper) {
        this.playlistRepository = playlistRepository;
        this.episodeRepository = episodeRepository;
        this.userRepository = userRepository;
        this.watchSessionRepository = watchSessionRepository;
        this.quizAttemptRepository = quizAttemptRepository;
        this.openAnswerSubmissionRepository = openAnswerSubmissionRepository;
        this.episodeRewardClaimRepository = episodeRewardClaimRepository;
        this.playlistBonusClaimRepository = playlistBonusClaimRepository;
        this.payoutRepository = payoutRepository;
        this.balanceAdjustmentRepository = balanceAdjustmentRepository;
        this.questionRepository = questionRepository;
        this.openQuestionRepository = openQuestionRepository;
        this.prettyMapper = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> buildBackupSnapshot() {
        List<Map<String, Object>> courses = playlistRepository.findAll().stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("title", p.getTitle());
            m.put("youtubePlaylistId", p.getYoutubePlaylistId());
            m.put("published", p.isPublished());
            m.put("archived", p.isArchived());
            m.put("episodeReward", p.getEpisodeReward());
            m.put("completionBonus", p.getCompletionBonus());
            return m;
        }).toList();

        List<Episode> allEpisodes = episodeRepository.findAll();
        List<Map<String, Object>> episodes = allEpisodes.stream().map(e -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.getId());
            m.put("courseId", e.getPlaylist() != null ? e.getPlaylist().getId() : null);
            m.put("episodeNumber", e.getEpisodeNumber());
            m.put("sortOrder", e.getSortOrder());
            m.put("title", e.getTitle());
            m.put("youtubeVideoId", e.getYoutubeVideoId());
            m.put("durationSeconds", e.getDurationSeconds());
            m.put("enabled", e.isEnabled());
            m.put("archived", e.isArchived());
            return m;
        }).toList();

        List<Map<String, Object>> students = userRepository.findAllByOrderByIdAsc().stream()
                .filter(u -> u.getRole() == Role.ROLE_STUDENT)
                .map(u -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", u.getId());
                    m.put("username", u.getUsername());
                    m.put("fullName", u.getFullName());
                    m.put("role", u.getRole().name());
                    m.put("enabled", u.isEnabled());
                    m.put("mustChangePassword", u.isMustChangePassword());
                    m.put("lastLoginAt", str(u.getLastLoginAt()));
                    m.put("createdAt", str(u.getCreatedAt()));
                    return m;
                }).toList();

        List<Map<String, Object>> watchProgress = watchSessionRepository.findAll().stream().map(ws -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ws.getId());
            m.put("studentId", ws.getStudent() != null ? ws.getStudent().getId() : null);
            m.put("episodeId", ws.getEpisode() != null ? ws.getEpisode().getId() : null);
            m.put("verifiedWatchSeconds", ws.getVerifiedWatchSeconds());
            m.put("watchMode", ws.getLockedWatchMode() != null ? ws.getLockedWatchMode().name() : null);
            m.put("adminUnlocked", ws.isAdminUnlocked());
            m.put("lastHeartbeatAt", str(ws.getLastHeartbeatAt()));
            return m;
        }).toList();

        List<Map<String, Object>> attempts = quizAttemptRepository.findAllWithStudentAndEpisodeOrderByAttemptedAtDesc().stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("studentId", a.getStudent().getId());
            m.put("studentUsername", a.getStudent().getUsername());
            m.put("episodeId", a.getEpisode().getId());
            m.put("scorePercentage", a.getScorePercentage());
            m.put("passed", Boolean.TRUE.equals(a.getPassed()));
            m.put("attemptedAt", str(a.getAttemptedAt()));
            return m;
        }).toList();

        List<Map<String, Object>> openSubmissions = openAnswerSubmissionRepository.findAllWithDetailsOrderBySubmittedAtDesc().stream().map(oas -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", oas.getId());
            m.put("studentId", oas.getStudent().getId());
            m.put("episodeId", oas.getEpisode().getId());
            m.put("status", oas.getStatus().name());
            m.put("answerText", oas.getAnswerText());
            m.put("submittedAt", str(oas.getSubmittedAt()));
            return m;
        }).toList();

        List<Map<String, Object>> rewards = episodeRewardClaimRepository.findAll().stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("studentId", r.getStudent() != null ? r.getStudent().getId() : null);
            m.put("episodeId", r.getEpisode() != null ? r.getEpisode().getId() : null);
            m.put("rewardAmount", r.getRewardAmount());
            m.put("watchMode", r.getWatchMode() != null ? r.getWatchMode().name() : null);
            m.put("claimedAt", str(r.getClaimedAt()));
            return m;
        }).toList();

        List<Map<String, Object>> bonuses = playlistBonusClaimRepository.findAll().stream().map(b -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", b.getId());
            m.put("studentId", b.getStudent() != null ? b.getStudent().getId() : null);
            m.put("courseId", b.getPlaylist() != null ? b.getPlaylist().getId() : null);
            m.put("bonusAmount", b.getBonusAmount());
            m.put("claimedAt", str(b.getClaimedAt()));
            return m;
        }).toList();

        List<Map<String, Object>> payouts = payoutRepository.findAllWithStudentOrderByCreatedAtDesc().stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("studentId", p.getStudent().getId());
            m.put("studentUsername", p.getStudent().getUsername());
            m.put("amount", p.getAmount());
            m.put("payoutType", p.getPayoutType());
            m.put("note", p.getNote());
            m.put("voided", p.isVoided());
            m.put("paidAt", str(p.getPaidAt()));
            return m;
        }).toList();

        List<Map<String, Object>> adjustments = balanceAdjustmentRepository.findAllWithStudentOrderByTimestampDesc().stream().map(adj -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", adj.getId());
            m.put("studentId", adj.getStudent().getId());
            m.put("studentUsername", adj.getStudent().getUsername());
            m.put("amount", adj.getAmount());
            m.put("note", adj.getNote());
            m.put("createdBy", adj.getAdmin());
            m.put("timestamp", str(adj.getTimestamp()));
            return m;
        }).toList();

        List<Map<String, Object>> questions = new ArrayList<>();
        for (Episode ep : allEpisodes) {
            for (Question q : questionRepository.findByEpisodeIdWithOptions(ep.getId())) {
                Map<String, Object> qm = new LinkedHashMap<>();
                qm.put("id", q.getId());
                qm.put("episodeId", ep.getId());
                qm.put("questionText", q.getQuestionText());
                qm.put("type", q.getType() != null ? q.getType().name() : "RECALL");
                qm.put("status", q.getStatus() != null ? q.getStatus().name() : "DRAFT");
                qm.put("evidenceTimestamp", q.getEvidenceTimestamp());
                qm.put("options", q.getOptions().stream()
                        .map(o -> Map.of("optionText", o.getOptionText(), "isCorrect", Boolean.TRUE.equals(o.getIsCorrect())))
                        .toList());
                questions.add(qm);
            }
        }

        List<Map<String, Object>> openQuestions = openQuestionRepository.findAll().stream().map(oq -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", oq.getId());
            m.put("episodeId", oq.getEpisode() != null ? oq.getEpisode().getId() : null);
            m.put("promptText", oq.getPromptText());
            m.put("status", oq.getStatus() != null ? oq.getStatus().name() : "DRAFT");
            m.put("evidenceTimestamp", oq.getEvidenceTimestamp());
            return m;
        }).toList();

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("exportedAt", Instant.now().toString());
        root.put("restoreNote", RESTORE_NOTE);
        root.put("courses", courses);
        root.put("episodes", episodes);
        root.put("students", students);
        root.put("watchProgress", watchProgress);
        root.put("quizAttempts", attempts);
        root.put("openAnswerSubmissions", openSubmissions);
        root.put("rewards", rewards);
        root.put("courseBonuses", bonuses);
        root.put("payouts", payouts);
        root.put("adjustments", adjustments);
        root.put("questions", questions);
        root.put("openQuestions", openQuestions);
        return root;
    }

    @Transactional(readOnly = true)
    public byte[] exportAsJsonBytes() {
        try {
            return prettyMapper.writeValueAsBytes(buildBackupSnapshot());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize JSON backup");
        }
    }

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public byte[] exportAsCsvBytes() {
        Map<String, Object> snap = buildBackupSnapshot();
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("record_type,id,student_id,episode_or_course_id,status_or_type,amount_or_seconds,title_or_username,detail,timestamp\r\n");
        appendRows(sb, "NOTE", List.of(Map.of("id", 0, "detail", RESTORE_NOTE)), "id", null, null, null, null, null, "detail", null);
        appendRows(sb, "COURSE", (List<Map<String, Object>>) snap.get("courses"), "id", null, "youtubePlaylistId", "published", "episodeReward", "title", "completionBonus", null);
        appendRows(sb, "EPISODE", (List<Map<String, Object>>) snap.get("episodes"), "id", null, "courseId", "enabled", "durationSeconds", "title", "youtubeVideoId", null);
        appendRows(sb, "STUDENT", (List<Map<String, Object>>) snap.get("students"), "id", "id", null, "enabled", null, "username", "fullName", "createdAt");
        appendRows(sb, "PROGRESS", (List<Map<String, Object>>) snap.get("watchProgress"), "id", "studentId", "episodeId", "watchMode", "verifiedWatchSeconds", null, "adminUnlocked", "lastHeartbeatAt");
        appendRows(sb, "ATTEMPT", (List<Map<String, Object>>) snap.get("quizAttempts"), "id", "studentId", "episodeId", "passed", "scorePercentage", "studentUsername", null, "attemptedAt");
        appendRows(sb, "REWARD", (List<Map<String, Object>>) snap.get("rewards"), "id", "studentId", "episodeId", "watchMode", "rewardAmount", null, null, "claimedAt");
        appendRows(sb, "BONUS", (List<Map<String, Object>>) snap.get("courseBonuses"), "id", "studentId", "courseId", "BONUS", "bonusAmount", null, null, "claimedAt");
        appendRows(sb, "PAYOUT", (List<Map<String, Object>>) snap.get("payouts"), "id", "studentId", null, "payoutType", "amount", "studentUsername", "note", "paidAt");
        appendRows(sb, "ADJUSTMENT", (List<Map<String, Object>>) snap.get("adjustments"), "id", "studentId", null, "createdBy", "amount", "studentUsername", "note", "timestamp");
        appendRows(sb, "QUESTION", (List<Map<String, Object>>) snap.get("questions"), "id", null, "episodeId", "status", "evidenceTimestamp", "type", "questionText", null);
        appendRows(sb, "OPEN_QUESTION", (List<Map<String, Object>>) snap.get("openQuestions"), "id", null, "episodeId", "status", "evidenceTimestamp", null, "promptText", null);
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendRows(
            StringBuilder sb, String recordType, List<Map<String, Object>> rows,
            String kId, String kStudent, String kEp, String kStatus, String kAmt, String kTitle, String kDetail, String kTs) {
        if (rows == null) return;
        for (Map<String, Object> r : rows) {
            sb.append(csv(recordType)).append(',')
              .append(csv(val(r, kId))).append(',')
              .append(csv(val(r, kStudent))).append(',')
              .append(csv(val(r, kEp))).append(',')
              .append(csv(val(r, kStatus))).append(',')
              .append(csv(val(r, kAmt))).append(',')
              .append(csv(val(r, kTitle))).append(',')
              .append(csv(val(r, kDetail))).append(',')
              .append(csv(val(r, kTs))).append("\r\n");
        }
    }

    private static String val(Map<String, Object> r, String key) {
        if (key == null) return "";
        Object v = r.get(key);
        return v != null ? String.valueOf(v) : "";
    }

    private static String csv(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String safe = raw;
        char first = safe.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@') {
            safe = "'" + safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private static String str(Object o) {
        return o != null ? o.toString() : null;
    }
}
