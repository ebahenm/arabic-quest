// Channel abstraction for delivering admin NotificationEvents (e.g., IN_APP bell feed, TELEGRAM bot).
package com.arabicquest.service;

import com.arabicquest.model.NotificationEvent;

public interface AdminNotificationChannel {
    String channelName();
    boolean isConfigured();
    boolean deliver(NotificationEvent event);
}
