// Removes carried-over subtitle text before measuring repetition and building whole-second cues.
package com.arabicquest.service;

import com.arabicquest.service.TranscriptParserService.Cue;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class RollingSubtitleCues {
    private final List<Cue> cues;
    private final Set<String> seen = new HashSet<>();
    private String previousWindow = "";
    private String previousLine = "";
    private int lines;

    RollingSubtitleCues(List<Cue> cues) {
        this.cues = cues;
    }

    int lineCount() { return lines; }
    int repeatedLines() { return lines - seen.size(); }

    void add(int start, int end, List<String> displayLines) {
        String window = String.join(" ", displayLines);
        String fresh = TranscriptParserService.stripRollingOverlap(previousWindow, window);
        // A short carry-over line can be below the word overlap threshold.
        if (fresh.equals(window) && displayLines.getFirst().equalsIgnoreCase(previousLine)) {
            fresh = window.substring(previousLine.length()).trim();
        }
        previousWindow = window;
        previousLine = displayLines.getLast();
        end = Math.max(start + 1, end);

        if (fresh.isEmpty()) {
            Cue last = cues.getLast();
            if (start <= last.endSeconds() && end > last.endSeconds()) {
                cues.set(cues.size() - 1, new Cue(last.startSeconds(), end, last.text()));
            }
            return;
        }

        // Count only the portion of each line left after removing the rolling prefix.
        int skip = window.length() - fresh.length();
        for (String line : displayLines) {
            if (skip < line.length()) {
                lines++;
                seen.add(line.substring(Math.max(0, skip)).toLowerCase(Locale.ROOT));
            }
            skip -= line.length() + 1;
        }
        if (!cues.isEmpty()) {
            Cue last = cues.getLast();
            if (start <= last.startSeconds()) {
                // YouTube often emits several updates within one second.
                cues.set(cues.size() - 1, new Cue(last.startSeconds(), Math.max(end, last.endSeconds()),
                        last.text() + " " + fresh));
                return;
            }
            if (start < last.endSeconds()) {
                cues.set(cues.size() - 1, new Cue(last.startSeconds(), start, last.text()));
            }
        }
        cues.add(new Cue(start, end, fresh));
    }
}
