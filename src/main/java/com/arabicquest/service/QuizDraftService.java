// Page unread submissions separately from quiz drafts and activate only structurally valid drafts.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class QuizDraftService {
    private final QuestionRepository questions;
    private final OpenQuestionRepository prompts;
    private final OpenAnswerSubmissionRepository answers;

    public QuizDraftService(QuestionRepository questions, OpenQuestionRepository prompts,
                            OpenAnswerSubmissionRepository answers) {
        this.questions = questions;
        this.prompts = prompts;
        this.answers = answers;
    }

    public record Drafts(Long id, int number, String title, long count) {}
    public record Answer(Long id, String student, String episode, String answer) {}
    public record Inbox(List<Answer> answers, long unread, List<Drafts> drafts, long waiting) {}
    public record Approval(int approved, long remaining, int skipped) {}

    private Map<Long, Drafts> grouped() {
        var groups = new LinkedHashMap<Long, Drafts>();
        var rows = new ArrayList<>(questions.draftGroups(QuestionStatus.DRAFT));
        rows.addAll(prompts.draftGroups(QuestionStatus.DRAFT));
        for (var row : rows) {
            var id = (Long) row[0];
            var prev = groups.get(id);
            long count = (Long) row[3] + (prev == null ? 0 : prev.count());
            groups.put(id, new Drafts(id, (Integer) row[1], (String) row[2], count));
        }
        return groups;
    }

    @Transactional(readOnly = true)
    public Inbox inbox(int page) {
        if (page < 0) throw new IllegalArgumentException("Invalid page.");
        var written = answers.findUnreadWithDetailsOrderBySubmittedAtAsc(PageRequest.of(page, 10))
                .stream().map(a -> new Answer(a.getId(), a.getStudent().getFullName(),
                        a.getEpisode().getTitle(), a.getAnswerText())).toList();
        var drafts = List.copyOf(grouped().values());
        return new Inbox(written, answers.countUnread(), drafts, drafts.stream().mapToLong(Drafts::count).sum());
    }

    @Transactional
    public Approval approve(Long episodeId) {
        int approved = 0;
        int skipped = 0;
        for (var q : questions.waitingDrafts(QuestionStatus.DRAFT, episodeId)) {
            if (!GeneratedQuizApproval.valid(q)) { skipped++; continue; }
            q.setStatus(QuestionStatus.APPROVED);
            q.setActive(true);
            approved++;
        }
        for (var q : prompts.waitingDrafts(QuestionStatus.DRAFT, episodeId)) {
            if (!GeneratedQuizApproval.validPrompt(q.getPromptText())) { skipped++; continue; }
            q.setStatus(QuestionStatus.APPROVED);
            q.setActive(true);
            approved++;
        }
        long left = grouped().values().stream().mapToLong(Drafts::count).sum();
        return new Approval(approved, left, skipped);
    }
}
