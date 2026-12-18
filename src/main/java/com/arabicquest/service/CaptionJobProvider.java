// Keep the provider choice local to one episode, including split batches and retries.
package com.arabicquest.service;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

final class CaptionJobProvider {
    record Reply(String json, String provider) {}

    private final GeminiTextClient gemini;
    private final DeepSeekClient deepSeek;
    private final CaptionRetry retry;
    private final BooleanSupplier paidEnabled;
    private boolean useDeepSeek;

    CaptionJobProvider(GeminiTextClient gemini, DeepSeekClient deepSeek, CaptionRetry retry,
                       BooleanSupplier paidEnabled) {
        this.gemini = gemini;
        this.deepSeek = deepSeek;
        this.retry = retry;
        this.paidEnabled = paidEnabled;
    }

    private boolean paidAvailable() {
        return paidEnabled.getAsBoolean() && deepSeek != null && deepSeek.isConfigured();
    }

    Reply translate(String system, String prompt) {
        if (!useDeepSeek || !paidAvailable()) {
            if (!gemini.isConfigured() && !paidAvailable()) {
                throw new IllegalStateException("GEMINI_API_KEY is not configured.");
            }
            try {
                String json = retry.gemini(() -> gemini.callTextJson(system, prompt), paidAvailable());
                return new Reply(json, "GEMINI");
            } catch (AiUsageGuard.AiCostCapExceededException | CancellationException stop) {
                throw stop;
            } catch (RuntimeException failure) {
                if (!paidAvailable()) throw failure;
                useDeepSeek = CaptionRetry.overloaded(failure);
            }
        }
        String json = retry.counted("deepseek", () -> deepSeek.callChatJson(system, prompt, 4096));
        return new Reply(json, "DEEPSEEK");
    }
}
