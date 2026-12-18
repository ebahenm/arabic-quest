// Shared caption DTOs, HTML/link sanitization, line-length capping, and episode filename matching helpers.
package com.arabicquest.service;

import com.arabicquest.model.Episode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

public final class CaptionSanitizerSupport {

    public static final int MAX_LINE_LENGTH = 160;
    public static final int MAX_WINDOW_SECONDS = 600;
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern URL_PATTERN = Pattern.compile("(?i)(?:https?://\\S+|www\\.\\S+|\\b[a-z0-9-]+\\.(?:com|org|net|io|tv|co)/\\S*)");
    private static final Pattern EPISODE_TAG_PATTERN = Pattern.compile("(?i)(?:ep(?:isode)?|حلقة|الحلقة)[\\s_\\-.#]*(\\d{1,3})");
    private static final Pattern NUMBER_TOKEN_PATTERN = Pattern.compile("(?<!\\d)(\\d{1,3})(?!\\d)");

    private CaptionSanitizerSupport() {}

    public record CaptionCueDto(int startSec, int endSec, String text) {}

    public static String sanitizeCaptionLine(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = HTML_TAG.matcher(raw).replaceAll(" ");
        s = URL_PATTERN.matcher(s).replaceAll(" ");
        s = s.replace("&nbsp;", " ")
             .replace("&amp;", "&")
             .replace("&lt;", "<")
             .replace("&gt;", ">")
             .replace("&quot;", "\"")
             .replace("&#39;", "'");
        s = s.replaceAll("[\\x00-\\x1F\\x7F]", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > MAX_LINE_LENGTH) {
            int cut = s.lastIndexOf(' ', MAX_LINE_LENGTH - 3);
            if (cut < MAX_LINE_LENGTH / 2) cut = MAX_LINE_LENGTH - 3;
            s = s.substring(0, cut).trim() + "...";
        }
        return s;
    }

    static final String ARABIC_WARNING = "Arabic file detected — upload this in Arabic Transcript Upload first, then click Translate next N episodes.";

    static boolean mostlyArabic(String text) {
        long letters = text.codePoints().filter(Character::isLetter).count();
        long arabic = text.codePoints().filter(Character::isLetter)
                .filter(c -> c >= '\u0600' && c <= '\u06FF').count();
        return arabic * 2 > letters;
    }

    public static String sanitizeFileLabel(String rawName) {
        if (rawName == null || rawName.isBlank()) return "caption.vtt";
        String base = rawName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        return base.replaceAll("[\\r\\n\\t\\p{Cntrl}]", "").trim();
    }

    public record MatchResult(Episode episode, String status, String reason) {}

    public static MatchResult matchEpisode(String safeLabel, List<Episode> candidates, Long explicitEpisodeId) {
        String baseName = safeLabel.replaceFirst("(?i)\\.(srt|vtt)$", "");
        String strippedLang = baseName.replaceFirst("(?i)\\.[a-z]{2,3}(-[a-z]{2,4})?$", "");
        List<Episode> exactVideoMatches = candidates.stream()
                .filter(ep -> ep.getYoutubeVideoId() != null && ep.getYoutubeVideoId().length() >= 6
                        && (baseName.equals(ep.getYoutubeVideoId()) || strippedLang.equals(ep.getYoutubeVideoId())))
                .toList();
        if (exactVideoMatches.size() == 1) return new MatchResult(exactVideoMatches.getFirst(), "MATCHED", null);
        List<Episode> videoMatches = !exactVideoMatches.isEmpty() ? exactVideoMatches : candidates.stream()
                .filter(ep -> ep.getYoutubeVideoId() != null && ep.getYoutubeVideoId().length() >= 6 && baseName.contains(ep.getYoutubeVideoId()))
                .toList();
        if (videoMatches.size() == 1) return new MatchResult(videoMatches.getFirst(), "MATCHED", null);
        if (videoMatches.size() > 1) {
            if (explicitEpisodeId != null) {
                Optional<Episode> exact = videoMatches.stream().filter(e -> Objects.equals(e.getId(), explicitEpisodeId)).findFirst();
                if (exact.isPresent()) return new MatchResult(exact.get(), "MATCHED", null);
            }
            return new MatchResult(null, "AMBIGUOUS", "Multiple episodes match YouTube video ID in filename.");
        }
        if (explicitEpisodeId != null && candidates.size() == 1 && Objects.equals(candidates.getFirst().getId(), explicitEpisodeId)) {
            return new MatchResult(candidates.getFirst(), "MATCHED", null);
        }

        Set<Integer> extractedNums = new LinkedHashSet<>();
        Matcher tagged = EPISODE_TAG_PATTERN.matcher(baseName);
        while (tagged.find()) extractedNums.add(Integer.parseInt(tagged.group(1)));
        if (extractedNums.isEmpty()) {
            Matcher numMatcher = NUMBER_TOKEN_PATTERN.matcher(baseName);
            while (numMatcher.find()) extractedNums.add(Integer.parseInt(numMatcher.group(1)));
        }
        if (extractedNums.size() > 1) return new MatchResult(null, "AMBIGUOUS", "Ambiguous episode numbers in filename: " + extractedNums);
        if (extractedNums.size() == 1) {
            int targetNum = extractedNums.iterator().next();
            List<Episode> numMatches = candidates.stream().filter(e -> Objects.equals(e.getEpisodeNumber(), targetNum)).toList();
            if (numMatches.size() == 1) return new MatchResult(numMatches.getFirst(), "MATCHED", null);
            if (numMatches.size() > 1) {
                if (explicitEpisodeId != null) {
                    Optional<Episode> exact = numMatches.stream().filter(e -> Objects.equals(e.getId(), explicitEpisodeId)).findFirst();
                    if (exact.isPresent()) return new MatchResult(exact.get(), "MATCHED", null);
                }
                return new MatchResult(null, "AMBIGUOUS", "Episode number " + targetNum + " matches multiple courses; select a course first.");
            }
            return new MatchResult(null, "UNMATCHED", "No episode found with episode number " + targetNum + ".");
        }
        if (explicitEpisodeId != null) {
            Optional<Episode> exact = candidates.stream().filter(e -> Objects.equals(e.getId(), explicitEpisodeId)).findFirst();
            if (exact.isPresent()) return new MatchResult(exact.get(), "MATCHED", null);
        }
        return new MatchResult(null, "UNMATCHED", "Could not match filename to an episode number or YouTube video ID.");
    }

    public static byte[] gzipBytes(byte[] raw) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(64, raw.length / 2));
        try (GZIPOutputStream gzip = new GZIPOutputStream(bos)) {
            gzip.write(raw);
        }
        return bos.toByteArray();
    }

    public static byte[] toUtf8Bytes(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }
}
