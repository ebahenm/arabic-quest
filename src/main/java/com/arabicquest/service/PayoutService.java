// Manages student earnings, payouts, voiding, balance adjustments, and ledger reports.
package com.arabicquest.service;

import com.arabicquest.config.BrandConstants;
import com.arabicquest.dto.BalanceAdjustmentResponse;
import com.arabicquest.dto.EarningsSummaryResponse;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PayoutService {

    private static final Logger log = LoggerFactory.getLogger(PayoutService.class);
    public static final String OLD_SYSTEM_ADJUSTMENT_NOTE = "Earnings from the old system, already paid";

    private final UserRepository userRepository;
    private final EpisodeRewardClaimRepository episodeRewardClaimRepository;
    private final PlaylistBonusClaimRepository playlistBonusClaimRepository;
    private final OpenAnswerSubmissionRepository openAnswerSubmissionRepository;
    private final PayoutRepository payoutRepository;
    private final BalanceAdjustmentRepository balanceAdjustmentRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final WatchSessionRepository watchSessionRepository;
    private final EpisodeRepository episodeRepository;
    private final PlaylistRepository playlistRepository;
    private final AdminAuditEventRepository adminAuditEventRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    public PayoutService(
            UserRepository userRepository, EpisodeRewardClaimRepository episodeRewardClaimRepository,
            PlaylistBonusClaimRepository playlistBonusClaimRepository, OpenAnswerSubmissionRepository openAnswerSubmissionRepository,
            PayoutRepository payoutRepository, BalanceAdjustmentRepository balanceAdjustmentRepository,
            QuizAttemptRepository quizAttemptRepository, WatchSessionRepository watchSessionRepository,
            EpisodeRepository episodeRepository, PlaylistRepository playlistRepository,
            AdminAuditEventRepository adminAuditEventRepository) {
        this.userRepository = userRepository;
        this.episodeRewardClaimRepository = episodeRewardClaimRepository;
        this.playlistBonusClaimRepository = playlistBonusClaimRepository;
        this.openAnswerSubmissionRepository = openAnswerSubmissionRepository;
        this.payoutRepository = payoutRepository;
        this.balanceAdjustmentRepository = balanceAdjustmentRepository;
        this.quizAttemptRepository = quizAttemptRepository;
        this.watchSessionRepository = watchSessionRepository;
        this.episodeRepository = episodeRepository;
        this.playlistRepository = playlistRepository;
        this.adminAuditEventRepository = adminAuditEventRepository;
    }

    @Transactional(readOnly = true)
    public EarningsSummaryResponse getStudentEarnings(String username) {
        User student = userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + username));

        BigDecimal episodeEarned = episodeRewardClaimRepository.calculateTotalEpisodeRewardsByStudent(student.getId());
        BigDecimal bonusEarned = playlistBonusClaimRepository.calculateTotalBonusesByStudent(student.getId());
        BigDecimal adjustmentsTotal = balanceAdjustmentRepository.calculateTotalAdjustmentsByStudent(student.getId());
        BigDecimal totalEarned = episodeEarned.add(bonusEarned).add(adjustmentsTotal);

        BigDecimal pendingReviewAmount = BigDecimal.ZERO;
        long pendingReviewCount = 0L;

        BigDecimal totalPaid = payoutRepository.calculateTotalPaidToStudent(student.getId());
        BigDecimal balanceOwed = totalEarned.subtract(totalPaid);

        List<Playlist> publishedCourses = playlistRepository.findPublishedActiveOrderBySortOrderAsc();
        long totalEpisodes = 0;
        long passedEpisodes = 0;
        boolean bonusUnlocked = false;
        BigDecimal bonusAmount = BrandConstants.DEFAULT_COMPLETION_BONUS;
        for (int i = 0; i < publishedCourses.size(); i++) {
            Playlist c = publishedCourses.get(i);
            totalEpisodes += episodeRepository.countActiveByPlaylistId(c.getId());
            passedEpisodes += episodeRewardClaimRepository
                    .countClaimedActiveEpisodesByStudentAndPlaylist(student.getId(), c.getId());
            if (playlistBonusClaimRepository.existsByStudentIdAndPlaylistId(student.getId(), c.getId())) {
                bonusUnlocked = true;
            }
            if (i == 0 && c.getCompletionBonus() != null) {
                bonusAmount = c.getCompletionBonus();
            }
        }

        return new EarningsSummaryResponse(
                student.getUsername(), totalEarned, pendingReviewAmount, pendingReviewCount,
                totalPaid, balanceOwed, passedEpisodes, totalEpisodes, bonusUnlocked, bonusAmount);
    }

    @Transactional
    public Payout markAsPaid(Long studentId, BigDecimal amount, String note) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payout amount must be greater than $0.00");
        }
        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found with id: " + studentId));
        String cleanNote = (note != null && !note.isBlank()) ? note.trim() : "Cash/Transfer Payout";
        Payout payout = new Payout(student, amount, cleanNote);
        payout.setIsPaid(true);
        payout.setPaidAt(LocalDateTime.now());
        payout.setVoided(false);
        payout.setPayoutType("REGULAR");
        Payout saved = payoutRepository.save(payout);
        notifyStudentPayoutSafely(student.getId());
        return saved;
    }

    @Transactional
    public Payout markAsPaid(Long studentId, BigDecimal amount, String note, String payoutType, Boolean advanceConfirmed, String adminUsername) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payout amount must be greater than $0.00");
        }

        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found with id: " + studentId));

        EarningsSummaryResponse currentSummary = getStudentEarnings(student.getUsername());
        BigDecimal currentOwed = currentSummary.getBalanceOwed().max(BigDecimal.ZERO);
        boolean exceedsOwed = amount.compareTo(currentOwed) > 0;
        if (exceedsOwed && Boolean.FALSE.equals(advanceConfirmed)) {
            throw new IllegalArgumentException("Payout exceeds current balance owed ($" + currentOwed + "). Please confirm Advance Payment.");
        }

        String resolvedType = (exceedsOwed || "ADVANCE".equalsIgnoreCase(payoutType)) ? "ADVANCE" : "REGULAR";
        String cleanNote = (note != null && !note.isBlank()) ? note.trim()
                : ("ADVANCE".equals(resolvedType) ? "Advance / Prepaid Credit Payout" : "Cash/Transfer Payout");
        Payout payout = new Payout(student, amount, cleanNote);
        payout.setIsPaid(true);
        payout.setPaidAt(LocalDateTime.now());
        payout.setVoided(false);
        payout.setPayoutType(resolvedType);

        Payout saved = payoutRepository.save(payout);
        String cleanAdmin = (adminUsername != null && !adminUsername.isBlank()) ? adminUsername.trim() : "admin";
        adminAuditEventRepository.save(new AdminAuditEvent(
                student.getId(), student.getUsername(), cleanAdmin, "PAYOUT_" + resolvedType,
                "Recorded $" + saved.getAmount() + " " + resolvedType + " payout (" + cleanNote + ")"));
        notifyStudentPayoutSafely(student.getId());
        return saved;
    }

    private void notifyStudentPayoutSafely(Long studentId) {
        if (eventPublisher == null || studentId == null) return;
        try {
            eventPublisher.publishEvent(new NotificationDomainEvents.StudentTriggerEvent(
                    studentId, NotificationDomainEvents.PAYMENT_RECEIVED, null,
                    "Payment recorded", "A payout has been recorded on your Turathtona account.", false));
        } catch (Exception ignored) {}
    }

    @Transactional
    public Payout voidPayout(Long payoutId, String reason, String adminUsername) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A reason is required to void a payout");
        }
        Payout payout = payoutRepository.findByIdWithStudent(payoutId)
                .orElseThrow(() -> new IllegalArgumentException("Payout not found with id: " + payoutId));
        if (payout.isVoided()) {
            throw new IllegalArgumentException("Payout is already voided");
        }
        String cleanReason = reason.trim();
        String cleanAdmin = (adminUsername != null && !adminUsername.isBlank()) ? adminUsername.trim() : "admin";
        payout.setVoided(true);
        payout.setVoidReason(cleanReason);
        payout.setVoidedBy(cleanAdmin);
        payout.setVoidedAt(LocalDateTime.now());
        Payout saved = payoutRepository.save(payout);
        log.info("AUDIT [VOID_PAYOUT] payoutId={}, studentUsername={}, amount={}, admin={}, reason={}",
                saved.getId(), saved.getStudent().getUsername(), saved.getAmount(), cleanAdmin, cleanReason);
        adminAuditEventRepository.save(new AdminAuditEvent(
                saved.getStudent().getId(),
                saved.getStudent().getUsername(),
                cleanAdmin,
                "VOID_PAYOUT",
                "Voided payout #" + saved.getId() + " ($" + saved.getAmount() + "): " + cleanReason
        ));
        return saved;
    }

    @Transactional
    public BalanceAdjustment createAdjustment(Long studentId, BigDecimal amount, String note, String adminUsername) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Adjustment amount must be non-zero");
        }
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("Adjustment note is required");
        }
        User student = userRepository.findByIdForUpdate(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found with id: " + studentId));
        String cleanNote = note.trim();
        String cleanAdmin = (adminUsername != null && !adminUsername.isBlank()) ? adminUsername.trim() : "admin";

        BalanceAdjustment adjustment = new BalanceAdjustment(student, amount, cleanNote, cleanAdmin);
        BalanceAdjustment saved = balanceAdjustmentRepository.save(adjustment);
        log.info("AUDIT [BALANCE_ADJUSTMENT] adjustmentId={}, studentUsername={}, amount={}, admin={}, note={}",
                saved.getId(), student.getUsername(), saved.getAmount(), cleanAdmin, cleanNote);
        adminAuditEventRepository.save(new AdminAuditEvent(
                student.getId(),
                student.getUsername(),
                cleanAdmin,
                "BALANCE_ADJUSTMENT",
                "Recorded $" + saved.getAmount() + " balance adjustment: " + cleanNote
        ));
        return saved;
    }

    @Transactional(readOnly = true)
    public List<BalanceAdjustmentResponse> listAdjustmentsForStudent(Long studentId) {
        if (!userRepository.existsById(studentId)) {
            throw new IllegalArgumentException("Student not found with id: " + studentId);
        }
        return balanceAdjustmentRepository.findByStudentIdOrderByTimestampDesc(studentId)
                .stream()
                .map(BalanceAdjustmentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<BalanceAdjustmentResponse> listAllAdjustments() {
        return balanceAdjustmentRepository.findAllWithStudentOrderByTimestampDesc()
                .stream()
                .map(BalanceAdjustmentResponse::from)
                .toList();
    }

    @Transactional
    public void reconcileLegacyPaidThirtyNegativeBalances(String adminUsername) {
        List<User> students = userRepository.findByRole(Role.ROLE_STUDENT);
        BigDecimal thirty = new BigDecimal("30.00");
        for (User student : students) {
            if (balanceAdjustmentRepository.existsByStudentIdAndNote(student.getId(), OLD_SYSTEM_ADJUSTMENT_NOTE)) {
                continue;
            }
            boolean hasAdvancePayout = payoutRepository.findByStudentIdOrderByCreatedAtDesc(student.getId())
                    .stream()
                    .anyMatch(p -> !p.isVoided() && "ADVANCE".equalsIgnoreCase(p.getPayoutType()));
            if (hasAdvancePayout) {
                continue;
            }
            BigDecimal episodeEarned = episodeRewardClaimRepository.calculateTotalEpisodeRewardsByStudent(student.getId());
            BigDecimal bonusEarned = playlistBonusClaimRepository.calculateTotalBonusesByStudent(student.getId());
            BigDecimal adjustmentsTotal = balanceAdjustmentRepository.calculateTotalAdjustmentsByStudent(student.getId());
            BigDecimal totalEarned = episodeEarned.add(bonusEarned).add(adjustmentsTotal);
            BigDecimal totalPaid = payoutRepository.calculateTotalPaidToStudent(student.getId());
            BigDecimal balanceOwed = totalEarned.subtract(totalPaid);

            if (totalEarned.compareTo(BigDecimal.ZERO) == 0
                    && totalPaid.compareTo(thirty) == 0
                    && balanceOwed.compareTo(thirty.negate()) == 0) {
                long claimCount = episodeRewardClaimRepository.findClaimedEpisodeIdsByStudentId(student.getId()).size();
                long payoutCount = payoutRepository.findByStudentIdOrderByCreatedAtDesc(student.getId()).size();
                long attemptCount = quizAttemptRepository.findByStudentIdOrderByAttemptedAtDesc(student.getId()).size();
                long sessionCount = watchSessionRepository.findByStudentId(student.getId()).size();
                long adjCount = balanceAdjustmentRepository.findByStudentIdOrderByTimestampDesc(student.getId()).size();

                log.info("AUDIT [LEGACY_BALANCE_REPORT] Student '{}' (id={}): BEFORE adjustment -> " +
                                "Earned=${}, Paid=${}, Owed=${} | DB rows: rewardClaims={}, payouts={}, quizAttempts={}, watchSessions={}, adjustments={}. " +
                                "Reason Earned was $0.00: episodes finished on old site version before EpisodeRewardClaim ledger existed (or cleared by legacy reset), while genuine $30.00 payout row remained.",
                        student.getUsername(), student.getId(), totalEarned, totalPaid, balanceOwed,
                        claimCount, payoutCount, attemptCount, sessionCount, adjCount);

                createAdjustment(student.getId(), thirty, OLD_SYSTEM_ADJUSTMENT_NOTE, adminUsername);

                BigDecimal newEarned = totalEarned.add(thirty);
                BigDecimal newOwed = newEarned.subtract(totalPaid);
                log.info("AUDIT [LEGACY_BALANCE_REPORT] Student '{}' (id={}): AFTER adjustment -> Earned=${}, Paid=${}, Owed=${}",
                        student.getUsername(), student.getId(), newEarned, totalPaid, newOwed);
            }
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> buildStudentLedgerReport(Long studentId) {
        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found with id: " + studentId));
        EarningsSummaryResponse summary = getStudentEarnings(student.getUsername());
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("studentId", student.getId());
        report.put("username", student.getUsername());
        report.put("fullName", student.getFullName());
        report.put("totalEarned", summary.getTotalEarned());
        report.put("totalPaid", summary.getTotalPaid());
        report.put("balanceOwed", summary.getBalanceOwed());
        report.put("rewardClaimEpisodeIds", episodeRewardClaimRepository.findClaimedEpisodeIdsByStudentId(studentId));
        report.put("payoutsCount", payoutRepository.findByStudentIdOrderByCreatedAtDesc(studentId).size());
        report.put("attemptsCount", quizAttemptRepository.findByStudentIdOrderByAttemptedAtDesc(studentId).size());
        report.put("watchSessionsCount", watchSessionRepository.findByStudentId(studentId).size());
        report.put("adjustments", listAdjustmentsForStudent(studentId));
        return report;
    }
}
