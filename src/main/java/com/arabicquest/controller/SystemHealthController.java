// Admin-only System Health & Diagnostics endpoint exposing DB status, uptime/version, recent sanitized errors, AI caps, and top payload endpoints.
package com.arabicquest.controller;

import com.arabicquest.service.AiUsageGuard;
import com.arabicquest.service.DatabaseAvailabilityService;
import com.arabicquest.service.DiagnosticsTrackerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/system")
public class SystemHealthController {

    private final DatabaseAvailabilityService databaseAvailabilityService;
    private final DiagnosticsTrackerService diagnosticsTracker;
    private final AiUsageGuard aiUsageGuard;
    private final String appVersion;

    public SystemHealthController(
            DatabaseAvailabilityService databaseAvailabilityService,
            DiagnosticsTrackerService diagnosticsTracker,
            AiUsageGuard aiUsageGuard,
            @Value("${app.version:2.4.0}") String appVersion) {
        this.databaseAvailabilityService = databaseAvailabilityService;
        this.diagnosticsTracker = diagnosticsTracker;
        this.aiUsageGuard = aiUsageGuard;
        this.appVersion = appVersion;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> getAdminSystemHealth() {
        boolean dbUp = databaseAvailabilityService.probeNow(1_500L);
        Map<String, Object> db = new LinkedHashMap<>();
        db.put("status", dbUp ? "UP" : "DOWN");
        db.put("latencyMs", databaseAvailabilityService.getLastLatencyMs());
        db.put("lastCheckedAt", databaseAvailabilityService.getLastCheckedAt().toString());
        db.put("lastError", databaseAvailabilityService.getLastError());

        Map<String, Object> aiUsage;
        if (dbUp) {
            try {
                aiUsage = aiUsageGuard.getDailyUsageSnapshot();
            } catch (Exception ex) {
                aiUsage = Map.of("available", false, "reason", "Temporarily unavailable");
            }
        } else {
            aiUsage = Map.of("available", false, "reason", "Database offline");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", dbUp ? "UP" : "DEGRADED");
        out.put("version", appVersion);
        out.put("javaVersion", System.getProperty("java.version", "21"));
        out.put("startedAt", diagnosticsTracker.getStartedAt().toString());
        out.put("uptimeSeconds", diagnosticsTracker.getUptimeSeconds());
        out.put("database", db);
        out.put("aiUsage", aiUsage);
        out.put("recentServerErrors", diagnosticsTracker.getRecentServerErrors());
        out.put("recentClientErrors", diagnosticsTracker.getRecentClientErrors());
        out.put("topEndpointsByPayload", diagnosticsTracker.getTopEndpointsByPayload(12));
        return ResponseEntity.ok(out);
    }
}
