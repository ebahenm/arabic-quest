// Pace caption requests and retry only transient Gemini failures within the daily budget.
package com.arabicquest.service;

import com.arabicquest.config.TooManyRequestsException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;

import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

@Component
class CaptionRetry {
    private static final int[] DELAYS_SECONDS = {2, 5, 10};
    private static final Set<Integer> RETRYABLE = Set.of(429, 500, 502, 503, 504);
    private final AiUsageGuard budget;

    CaptionRetry(AiUsageGuard budget) {
        this.budget = budget;
    }

    String gemini(Supplier<String> request) {
        return gemini(request, false);
    }

    String gemini(Supplier<String> request, boolean paidAvailable) {
        for (int attempt = 0; ; attempt++) {
            try {
                return counted("gemini", request);
            } catch (RuntimeException failure) {
                if (paidAvailable && overloaded(failure)) throw failure;
                if (attempt >= DELAYS_SECONDS.length || !transientFailure(failure)) throw failure;
                budget.assertCanCallCaption("gemini");
                pause(DELAYS_SECONDS[attempt] * 1000L);
            }
        }
    }

    static boolean overloaded(RuntimeException failure) {
        if (failure instanceof TooManyRequestsException) return true;
        int status;
        if (failure instanceof GeminiTextClient.TransportFailure transport) status = transport.status;
        else if (failure instanceof HttpStatusCodeException http) status = http.getStatusCode().value();
        else return false;
        return status == 429 || status == 503;
    }

    private boolean transientFailure(RuntimeException failure) {
        if (failure instanceof GeminiTextClient.TransportFailure transport) {
            return transport.status == 0 || RETRYABLE.contains(transport.status);
        }
        if (failure instanceof HttpStatusCodeException http) return RETRYABLE.contains(http.getStatusCode().value());
        return failure instanceof TooManyRequestsException || failure instanceof ResourceAccessException;
    }

    String counted(String provider, Supplier<String> request) {
        budget.assertCanCallCaption(provider);
        try (var scope = budget.enterCaptionBudgetScope()) {
            try {
                return request.get();
            } finally {
                if (!scope.isRecorded()) budget.recordCaptionCall(provider, 0, 0);
            }
        }
    }

    void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Caption translation interrupted");
        }
    }
}
