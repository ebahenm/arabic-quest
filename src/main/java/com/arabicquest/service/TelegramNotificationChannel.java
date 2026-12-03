// Delivers admin notifications via Telegram Bot API; skips silently with a warning if unconfigured and never logs TELEGRAM_BOT_TOKEN.
package com.arabicquest.service;

import com.arabicquest.model.NotificationEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class TelegramNotificationChannel implements AdminNotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(TelegramNotificationChannel.class);

    private volatile String botToken;
    private volatile String chatId;
    private volatile String apiBaseUrl;
    private volatile RestTemplate restTemplate;
    private final AtomicBoolean missingWarnLogged = new AtomicBoolean(false);

    public TelegramNotificationChannel(
            @Value("${TELEGRAM_BOT_TOKEN:}") String botToken,
            @Value("${TELEGRAM_ADMIN_CHAT_ID:}") String chatId,
            @Value("${TELEGRAM_API_BASE_URL:https://api.telegram.org}") String apiBaseUrl) {
        this.botToken = botToken != null ? botToken.trim() : "";
        this.chatId = chatId != null ? chatId.trim() : "";
        this.apiBaseUrl = cleanBaseUrl(apiBaseUrl);
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(10_000);
        rf.setReadTimeout(15_000);
        this.restTemplate = new RestTemplate(rf);
    }

    public void configureForTest(String botToken, String chatId, String apiBaseUrl, RestTemplate restTemplate) {
        this.botToken = botToken != null ? botToken.trim() : "";
        this.chatId = chatId != null ? chatId.trim() : "";
        if (apiBaseUrl != null && !apiBaseUrl.isBlank()) {
            this.apiBaseUrl = cleanBaseUrl(apiBaseUrl);
        }
        if (restTemplate != null) {
            this.restTemplate = restTemplate;
        }
        this.missingWarnLogged.set(false);
    }

    @Override
    public String channelName() {
        return "TELEGRAM";
    }

    @Override
    public boolean isConfigured() {
        return !botToken.isEmpty() && !chatId.isEmpty();
    }

    @Override
    public boolean deliver(NotificationEvent event) {
        String tokenSnapshot = this.botToken;
        String chatSnapshot = this.chatId;
        if (tokenSnapshot.isEmpty() || chatSnapshot.isEmpty()) {
            if (missingWarnLogged.compareAndSet(false, true)) {
                log.warn("Telegram notification channel skipped: TELEGRAM_BOT_TOKEN or TELEGRAM_ADMIN_CHAT_ID is not set.");
            }
            return false;
        }
        try {
            String url = this.apiBaseUrl + "/bot" + tokenSnapshot + "/sendMessage";
            String text = "🔔 Turathtona [" + event.getEventType() + "]\n" + event.getSummaryText();

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("chat_id", chatSnapshot);
            body.put("text", text);
            body.put("disable_web_page_preview", true);

            ResponseEntity<String> resp = restTemplate.postForEntity(url, new HttpEntity<>(body, headers), String.class);
            return resp.getStatusCode().is2xxSuccessful();
        } catch (Exception ex) {
            String raw = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            String safe = AiErrorSanitizer.sanitizeText(raw, tokenSnapshot)
                    .replace(tokenSnapshot, "[REDACTED]");
            log.warn("Telegram notification delivery failed ({}): {}", ex.getClass().getSimpleName(), safe);
            return false;
        }
    }

    private static String cleanBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) return "https://api.telegram.org";
        String s = raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
