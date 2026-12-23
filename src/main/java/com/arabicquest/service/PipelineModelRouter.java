// Select DeepSeek and Gemini for writing, verification and blind comparison.
package com.arabicquest.service;

import com.arabicquest.service.ClaudeClient.ClaudeMessageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PipelineModelRouter {

    private static final Logger log = LoggerFactory.getLogger(PipelineModelRouter.class);
    public static final String CLAUDE = "claude";
    public static final String GEMINI = "gemini";
    public static final String DEEPSEEK = "deepseek";

    private PipelineModelRouter() {}

    public record ProviderPlan(
            String writerProvider,
            String verifierProvider,
            String writerModelName,
            String verifierModelName
    ) {}

    public static ProviderPlan resolveProviders(
            String requestedWriter,
            ClaudeClient claudeClient,
            GeminiTextClient geminiTextClient,
            DeepSeekClient deepSeekClient) {
        boolean geminiOn = geminiTextClient != null && geminiTextClient.isConfigured();
        boolean deepSeekOn = deepSeekClient != null && deepSeekClient.isConfigured();
        String request = Objects.toString(requestedWriter, "").toLowerCase(Locale.ROOT);
        String writer = deepSeekOn && !(request.contains(GEMINI) && geminiOn) ? DEEPSEEK : GEMINI;
        String verifier = deepSeekOn && geminiOn ? (writer.equals(DEEPSEEK) ? GEMINI : DEEPSEEK) : writer;
        return new ProviderPlan(
                writer,
                verifier,
                modelNameFor(writer, claudeClient, geminiTextClient, deepSeekClient),
                modelNameFor(verifier, claudeClient, geminiTextClient, deepSeekClient)
        );
    }

    public static ClaudeMessageResponse callProviderDetailed(
            String preferredProvider,
            ClaudeClient claudeClient,
            GeminiTextClient geminiTextClient,
            DeepSeekClient deepSeekClient,
            AtomicBoolean geminiUnavailable,
            AtomicBoolean claudeUnavailable,
            AtomicBoolean deepSeekUnavailable,
            String systemPrompt,
            String userPrompt,
            int maxTokens,
            int geminiOnlyMaxAttempts,
            long backoffBaseMs) {
        AtomicBoolean gemUnavail = geminiUnavailable != null ? geminiUnavailable : new AtomicBoolean(false);
        AtomicBoolean dsUnavail = deepSeekUnavailable != null ? deepSeekUnavailable : new AtomicBoolean(false);

        boolean dsConfigured = deepSeekClient != null && deepSeekClient.isConfigured();
        boolean dsAvailable = dsConfigured && !dsUnavail.get();

        if (DEEPSEEK.equals(preferredProvider) && dsAvailable) {
            try {
                return deepSeekClient.callChatDetailed(systemPrompt, userPrompt, maxTokens);
            } catch (Exception dsEx) {
                if (!PipelineModelFallbackHelper.isClaudeFallbackError(dsEx)) {
                    throw (dsEx instanceof RuntimeException re) ? re : new IllegalStateException(dsEx);
                }
                dsUnavail.set(true);
                log.warn("DeepSeek call failed ({}); marking DeepSeek unavailable for job and falling back.", dsEx.getMessage());
                if (geminiTextClient == null || !geminiTextClient.isConfigured() || gemUnavail.get()) {
                    throw (dsEx instanceof RuntimeException re) ? re : new IllegalStateException(dsEx);
                }
            }
        }

        try {
            return PipelineModelFallbackHelper.callModelDetailed(
                    null, geminiTextClient, false, gemUnavail, null,
                    systemPrompt, userPrompt, maxTokens, dsAvailable ? 1 : geminiOnlyMaxAttempts, backoffBaseMs);
        } catch (RuntimeException primaryEx) {
            if (primaryEx instanceof AiUsageGuard.AiCostCapExceededException || !dsAvailable || dsUnavail.get()) {
                throw primaryEx;
            }
            gemUnavail.set(true);
            log.warn("Primary providers failed ({}); falling back to DeepSeek ({}).",
                    primaryEx.getMessage(), deepSeekClient.getModel());
            try {
                return deepSeekClient.callChatDetailed(systemPrompt, userPrompt, maxTokens);
            } catch (Exception dsEx) {
                dsUnavail.set(true);
                throw primaryEx;
            }
        }
    }

    public static String resolveEffectiveModel(
            String plannedProvider,
            ClaudeClient claudeClient,
            GeminiTextClient geminiTextClient,
            DeepSeekClient deepSeekClient,
            AtomicBoolean geminiUnavailable,
            AtomicBoolean claudeUnavailable,
            AtomicBoolean deepSeekUnavailable) {
        if (DEEPSEEK.equals(plannedProvider) && !isTrue(deepSeekUnavailable)) {
            return modelNameFor(DEEPSEEK, claudeClient, geminiTextClient, deepSeekClient);
        }
        if (GEMINI.equals(plannedProvider) && !isTrue(geminiUnavailable)) {
            return modelNameFor(GEMINI, claudeClient, geminiTextClient, deepSeekClient);
        }
        if (geminiTextClient != null && geminiTextClient.isConfigured() && !isTrue(geminiUnavailable)) {
            return geminiTextClient.getModel();
        }
        if (deepSeekClient != null && deepSeekClient.isConfigured() && !isTrue(deepSeekUnavailable)) {
            return deepSeekClient.getModel();
        }
        return modelNameFor(plannedProvider, claudeClient, geminiTextClient, deepSeekClient);
    }

    public static List<Map.Entry<String, String>> buildBlindComparePlan(
            DeepSeekClient deepSeekClient, SecureRandom random) {
        List<String> writers = new ArrayList<>(List.of(GEMINI));
        if (deepSeekClient != null && deepSeekClient.isConfigured()) {
            writers.add(DEEPSEEK);
        }
        Collections.shuffle(writers, random);
        List<String> setTags = List.of("SET_A", "SET_B", "SET_C");
        List<Map.Entry<String, String>> plan = new ArrayList<>();
        for (int i = 0; i < writers.size(); i++) {
            plan.add(Map.entry(setTags.get(i), writers.get(i)));
        }
        return plan;
    }

    public static String modelNameFor(
            String provider, ClaudeClient claude, GeminiTextClient gemini, DeepSeekClient deepSeek) {
        if (DEEPSEEK.equals(provider) && deepSeek != null) return deepSeek.getModel();
        return gemini != null ? gemini.getModel() : GeminiTextClient.DEFAULT_GEMINI_MODEL;
    }

    private static boolean isTrue(AtomicBoolean flag) {
        return flag != null && flag.get();
    }
}
