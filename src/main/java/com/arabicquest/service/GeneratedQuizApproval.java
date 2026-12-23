// Apply the quiz approval switch after all options and the answer key have been assembled.
package com.arabicquest.service;

import com.arabicquest.model.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.HashSet;

@Service
public class GeneratedQuizApproval {
    private final boolean enabled;

    public GeneratedQuizApproval(@Value("${QUIZ_AUTO_APPROVE_ENABLED:true}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean enabled() { return enabled; }

    public static boolean valid(Question question) {
        if (!validPrompt(question.getQuestionText()) || question.getOptions().size() != 4) return false;
        var labels = new HashSet<String>();
        int correct = 0;
        for (var option : question.getOptions()) {
            if (option == null || !validPrompt(option.getOptionText()) || option.getIsCorrect() == null
                    || !labels.add(option.getOptionText().strip())) return false;
            if (option.getIsCorrect()) correct++;
        }
        return correct == 1;
    }

    public static boolean validPrompt(String text) {
        return text != null && !text.isBlank();
    }

    public void apply(Question question, String source) {
        boolean approve = enabled && !comparison(source) && valid(question);
        question.setStatus(approve ? QuestionStatus.APPROVED : QuestionStatus.DRAFT);
        question.setActive(approve);
    }

    public QuestionStatus written(String prompt, String source) {
        return enabled && !comparison(source) && validPrompt(prompt) ? QuestionStatus.APPROVED : QuestionStatus.DRAFT;
    }

    private boolean comparison(String source) {
        return source != null && source.startsWith("SET_");
    }
}
