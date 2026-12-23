// Explain the student quiz threshold using active approved counts only.
package com.arabicquest.service;

import java.util.ArrayList;

public record QuizReadiness(long mcqs, long written) {
    public boolean ready() {
        return mcqs >= QuizService.SESSION_QUESTION_COUNT && written >= 1;
    }

    public String label() {
        int required = QuizService.SESSION_QUESTION_COUNT;
        var blockers = new ArrayList<String>();
        long missing = required - mcqs;
        if (missing > 0) blockers.add("Need " + missing + " more MCQ" + (missing == 1 ? "" : "s"));
        if (written == 0) blockers.add("Missing approved written question");
        return (ready() ? "Ready" : String.join(" · ", blockers)) + " · " + mcqs + "/" + required
                + " MCQs approved · " + written + " written approved";
    }
}
