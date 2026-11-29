// CRUD and moderation operations for episode MCQ and open-ended question banks, including instant report retirement.
package com.arabicquest.service;

import com.arabicquest.dto.QuestionBankAdminResponse;
import com.arabicquest.dto.QuestionReportRequest;
import com.arabicquest.dto.UpsertOpenQuestionRequest;
import com.arabicquest.dto.UpsertQuestionRequest;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.*;

@Service
public class QuestionBankService {

    private final EpisodeRepository episodeRepository;
    private final QuizRepository quizRepository;
    private final QuestionRepository questionRepository;
    private final OpenQuestionRepository openQuestionRepository;
    private final QuestionReportRepository questionReportRepository;
    private final StudentQuestionExposureRepository exposureRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final UserRepository userRepository;
    private final WatchProgressService watchProgressService;
    private final QuestionBankMutationHelper mutationHelper;
    private final SecureRandom secureRandom = new SecureRandom();
    @Autowired(required = false)
    private EpisodeTranscriptRepository transcriptRepository;

    @Autowired
    public QuestionBankService(
            EpisodeRepository episodeRepository,
            QuizRepository quizRepository,
            QuestionRepository questionRepository,
            OpenQuestionRepository openQuestionRepository,
            QuestionReportRepository questionReportRepository,
            StudentQuestionExposureRepository exposureRepository,
            QuizAttemptRepository quizAttemptRepository,
            UserRepository userRepository,
            WatchProgressService watchProgressService,
            QuestionBankMutationHelper mutationHelper) {
        this.episodeRepository = episodeRepository;
        this.quizRepository = quizRepository;
        this.questionRepository = questionRepository;
        this.openQuestionRepository = openQuestionRepository;
        this.questionReportRepository = questionReportRepository;
        this.exposureRepository = exposureRepository;
        this.quizAttemptRepository = quizAttemptRepository;
        this.userRepository = userRepository;
        this.watchProgressService = watchProgressService;
        this.mutationHelper = mutationHelper;
    }

    @Transactional
    public Map<String, Object> reportQuestion(String studentUsername, Long questionId, QuestionReportRequest req) {
        User student = userRepository.findByUsername(studentUsername)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        Question question = questionRepository.findByIdWithQuizAndEpisode(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found"));
        Episode episode = question.getQuiz().getEpisode();

        boolean hasFailedAttempt = quizAttemptRepository
                .findTopByStudentIdAndEpisodeIdAndPassedFalseOrderByAttemptedAtDesc(student.getId(), episode.getId())
                .isPresent();
        if (!hasFailedAttempt) {
            throw new IllegalArgumentException("Questions can only be reported after a failed quiz attempt on that episode.");
        }

        boolean wasExposed = exposureRepository.existsByStudentIdAndQuestionId(student.getId(), questionId);
        if (!wasExposed) {
            throw new IllegalArgumentException("You can only report questions that appeared in your quiz attempt.");
        }

        String cleanReason = (req != null && req.reason() != null && !req.reason().isBlank())
                ? req.reason().trim()
                : null;

        question.setReportCount(question.getReportCount() + 1);
        question.setStatus(QuestionStatus.RETIRED);
        question.setActive(false);
        questionRepository.save(question);

        QuestionReport report = new QuestionReport(student, episode, question, cleanReason);
        report.setResolved(true);
        questionReportRepository.save(report);
        watchProgressService.resetRetryCooldownForStudent(student, episode);

        return Map.of(
                "reported", true,
                "retired", true,
                "cooldownReset", true,
                "reportCount", question.getReportCount(),
                "message", "Question reported and immediately retired. Your retry cooldown has been reset."
        );
    }

    @Transactional(readOnly = true)
    public QuestionBankAdminResponse getEpisodeQuestionBank(
            Long episodeId,
            String statusFilter,
            String typeFilter,
            boolean reportedOnly) {
        Episode episode = episodeRepository.findById(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));

        List<Question> allQuestions = questionRepository.findByEpisodeIdWithOptions(episodeId);
        List<OpenQuestion> allOpens = openQuestionRepository.findByEpisodeIdOrderByIdAsc(episodeId);

        int approvedMcq = 0;
        int draftMcq = 0;
        int retiredMcq = 0;
        for (Question q : allQuestions) {
            if (q.getStatus() == QuestionStatus.APPROVED && q.isActive()) approvedMcq++;
            else if (q.getStatus() == QuestionStatus.DRAFT) draftMcq++;
            else if (q.getStatus() == QuestionStatus.RETIRED || !q.isActive()) retiredMcq++;
        }

        int approvedOpen = 0;
        int draftOpen = 0;
        for (OpenQuestion oq : allOpens) {
            if (oq.getStatus() == QuestionStatus.APPROVED && oq.isActive()) approvedOpen++;
            else if (oq.getStatus() == QuestionStatus.DRAFT) draftOpen++;
        }

        boolean needsReviewFilter = statusFilter != null && "NEEDS_REVIEW".equalsIgnoreCase(statusFilter.trim());
        QuestionStatus targetStatus = QuestionBankMutationHelper.parseStatusOrNull(statusFilter);
        QuestionType targetType = QuestionBankMutationHelper.parseTypeOrNull(typeFilter);

        List<QuestionBankAdminResponse.McqAdminItem> filteredQuestions = allQuestions.stream()
                .filter(q -> !needsReviewFilter || ("AUTO".equalsIgnoreCase(q.getSource()) && q.getStatus() != QuestionStatus.RETIRED))
                .filter(q -> targetStatus == null || q.getStatus() == targetStatus)
                .filter(q -> targetType == null || q.getType() == targetType)
                .filter(q -> !reportedOnly || q.getReportCount() > 0)
                .map(QuestionBankAdminResponse.McqAdminItem::from)
                .toList();

        List<QuestionBankAdminResponse.OpenQuestionAdminItem> filteredOpens = allOpens.stream()
                .filter(oq -> !needsReviewFilter || ("AUTO".equalsIgnoreCase(oq.getSource()) && oq.getStatus() != QuestionStatus.RETIRED))
                .filter(oq -> targetStatus == null || oq.getStatus() == targetStatus)
                .map(QuestionBankAdminResponse.OpenQuestionAdminItem::from)
                .toList();

        boolean ready = approvedMcq >= QuizService.SESSION_QUESTION_COUNT && approvedOpen >= 1;

        return new QuestionBankAdminResponse(
                episode.getId(),
                episode.getTitle(),
                episode.getYoutubeVideoId(),
                transcriptRepository != null && transcriptRepository.existsByEpisodeId(episode.getId()),
                episode.isNeedsReview(),
                approvedMcq,
                draftMcq,
                retiredMcq,
                approvedOpen,
                draftOpen,
                ready,
                filteredQuestions,
                filteredOpens
        );
    }

    @Transactional
    public QuestionBankAdminResponse.McqAdminItem createMcq(Long episodeId, UpsertQuestionRequest req) {
        QuestionBankMutationHelper.validateMcqRequest(req);
        Episode episode = episodeRepository.findById(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));

        Quiz quiz = quizRepository.findByEpisodeId(episodeId)
                .orElseGet(() -> quizRepository.save(new Quiz(episode)));
        quiz.setPassingScorePercentage(100.0);

        int nextOrder = quiz.getQuestions().size() + 1;
        Question q = new Question(quiz, req.questionText().trim(), nextOrder);
        q.setType(QuestionBankMutationHelper.parseTypeOrDefault(req.type()));
        q.setStatus(req.status() != null ? QuestionBankMutationHelper.parseStatusOrDefault(req.status(), QuestionStatus.APPROVED) : QuestionStatus.APPROVED);
        q.setActive(req.active() == null || req.active());
        q.setEvidence(req.evidence() != null ? req.evidence().trim() : null);
        q.setEvidenceTimestamp(req.evidenceTimestamp());
        q.setReportCount(0);

        List<UpsertQuestionRequest.OptionInput> shuffled = new ArrayList<>(req.options());
        Collections.shuffle(shuffled, secureRandom);
        for (UpsertQuestionRequest.OptionInput oi : shuffled) {
            q.getOptions().add(new QuestionOption(q, oi.optionText().trim(), Boolean.TRUE.equals(oi.isCorrect())));
        }

        return QuestionBankAdminResponse.McqAdminItem.from(questionRepository.save(q));
    }

    @Transactional
    public QuestionBankAdminResponse.McqAdminItem updateMcq(Long questionId, UpsertQuestionRequest req) {
        QuestionBankMutationHelper.validateMcqRequest(req);
        Question q = questionRepository.findByIdWithQuizAndEpisode(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found"));

        q.setQuestionText(req.questionText().trim());
        if (req.type() != null) q.setType(QuestionBankMutationHelper.parseTypeOrDefault(req.type()));
        if (req.status() != null) q.setStatus(QuestionBankMutationHelper.parseStatusOrDefault(req.status(), q.getStatus()));
        if (req.active() != null) q.setActive(req.active());
        if (req.evidence() != null) q.setEvidence(req.evidence().trim());
        if (req.evidenceTimestamp() != null) q.setEvidenceTimestamp(req.evidenceTimestamp());

        q.getOptions().clear();
        List<UpsertQuestionRequest.OptionInput> shuffled = new ArrayList<>(req.options());
        Collections.shuffle(shuffled, secureRandom);
        for (UpsertQuestionRequest.OptionInput oi : shuffled) {
            q.getOptions().add(new QuestionOption(q, oi.optionText().trim(), Boolean.TRUE.equals(oi.isCorrect())));
        }

        Question saved = questionRepository.save(q);
        resolveReportsAndResetStudentCooldowns(saved);
        return QuestionBankAdminResponse.McqAdminItem.from(saved);
    }

    @Transactional
    public QuestionBankAdminResponse.McqAdminItem approveMcq(Long questionId) {
        Question q = questionRepository.findByIdWithQuizAndEpisode(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found"));
        q.setStatus(QuestionStatus.APPROVED);
        q.setActive(true);
        if ("AUTO".equalsIgnoreCase(q.getSource())) {
            q.setSource("ADMIN_REVIEWED");
        }
        return QuestionBankAdminResponse.McqAdminItem.from(questionRepository.save(q));
    }

    @Transactional
    public QuestionBankAdminResponse.McqAdminItem retireMcq(Long questionId) {
        Question q = questionRepository.findByIdWithQuizAndEpisode(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found"));
        q.setStatus(QuestionStatus.RETIRED);
        q.setActive(false);
        Question saved = questionRepository.save(q);
        resolveReportsAndResetStudentCooldowns(saved);
        return QuestionBankAdminResponse.McqAdminItem.from(saved);
    }

    @Transactional
    public Map<String, Integer> bulkApproveDrafts(Long episodeId) {
        List<Question> questions = questionRepository.findByEpisodeIdWithOptions(episodeId);
        int approvedMcqs = 0;
        for (Question q : questions) {
            if (q.getStatus() == QuestionStatus.DRAFT) {
                q.setStatus(QuestionStatus.APPROVED);
                q.setActive(true);
                questionRepository.save(q);
                approvedMcqs++;
            }
        }
        List<OpenQuestion> opens = openQuestionRepository.findByEpisodeIdOrderByIdAsc(episodeId);
        int approvedOpens = 0;
        for (OpenQuestion oq : opens) {
            if (oq.getStatus() == QuestionStatus.DRAFT) {
                oq.setStatus(QuestionStatus.APPROVED);
                oq.setActive(true);
                openQuestionRepository.save(oq);
                approvedOpens++;
            }
        }
        return Map.of("approvedMcqs", approvedMcqs, "approvedOpenQuestions", approvedOpens);
    }

    @Transactional
    public QuestionBankAdminResponse.OpenQuestionAdminItem createOpenQuestion(Long episodeId, UpsertOpenQuestionRequest req) {
        return mutationHelper.createOpenQuestion(episodeId, req);
    }

    @Transactional
    public QuestionBankAdminResponse.OpenQuestionAdminItem updateOpenQuestion(Long openQuestionId, UpsertOpenQuestionRequest req) {
        return mutationHelper.updateOpenQuestion(openQuestionId, req);
    }

    @Transactional
    public QuestionBankAdminResponse.OpenQuestionAdminItem approveOpenQuestion(Long openQuestionId) {
        return mutationHelper.approveOpenQuestion(openQuestionId);
    }

    @Transactional
    public QuestionBankAdminResponse.OpenQuestionAdminItem retireOpenQuestion(Long openQuestionId) {
        return mutationHelper.retireOpenQuestion(openQuestionId);
    }

    private void resolveReportsAndResetStudentCooldowns(Question question) {
        List<QuestionReport> unresolved = questionReportRepository.findUnresolvedByQuestionId(question.getId());
        for (QuestionReport report : unresolved) {
            report.setResolved(true);
            questionReportRepository.save(report);
            watchProgressService.resetRetryCooldownForStudent(report.getStudent(), report.getEpisode());
        }
        if (!unresolved.isEmpty()) {
            question.setReportCount(0);
            questionRepository.save(question);
        }
    }
}
