# Turathtona Engineering Progress

Branch: `feature/carbon-stability-and-notifications`

## Part A — Stability, Resilience, Backups, Security & DeepSeek Fallback
- [x] **DB-Optional Startup & Auto-Recovery**: Explicit Hibernate dialects (`H2Dialect` / `PostgreSQLDialect`), `allow_jdbc_metadata_access: false` + `ddl-auto: none` in `prod`, Hikari `initializationFailTimeout = -1`, `DatabaseAvailabilityService`, `DatabaseHealthIndicator`, `StartupBackgroundBootstrapService` (background retries for schema patches, seeds, migrations, and stale job recovery), `DatabaseMaintenanceFilter`, and mobile-friendly `static/maintenance.html` + `maintenance-check.js` returning `503` while DB is offline and auto-recovering when reachable.
- [x] **Global Error Handling**: Consistent JSON errors (`error`, `message`, `correlationId`, `status`, `X-Correlation-Id`), secret redaction, zero stack traces, and DB outage `503` mapping.
- [x] **Health & Diagnostics**: Public minimal `/actuator/health` (with fast DB probe) plus admin-only `GET /api/admin/system/health` (`SystemHealthController`), `DiagnosticsTrackerService`, and `private-hq/pages/system-health-panel.js`.
- [x] **Payload & Query Guards**: Unmapped `Episode.vocabularyJson` (accessed only via native ID queries) so student/admin lists select zero transcript/cues/vocabulary blobs; Hibernate slow-query threshold (`250ms`), DEBUG slow-endpoint logging, and pagination (`page`/`limit`) on admin lists.
- [x] **Backups**: `AdminBackupService`, `AdminBackupController` (`GET /api/admin/backups/export?format=json|csv`), and `private-hq/pages/admin-backup-panel.js` with restore instructions and zero password hashes or transcripts.
- [x] **Security Sweep**: CSP (YouTube IFrame + Google Sign-In compatible), HSTS, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, `SensitiveEndpointRateLimitFilter`, production `Secure; HttpOnly; SameSite=Strict` cookies, `.github/dependabot.yml`, and CI secret-scanning step in `.github/workflows/ci.yml`.
- [x] **DeepSeek Fallback Safety**: When DeepSeek succeeds in Pass 1 and both Claude and Gemini fail in Pass 2/3, Pass 2/3 complete with DeepSeek and save generated questions as `DRAFT` (`singleModel = true`) instead of discarding them.
- [x] **Part A & Critical-Path Smoke Tests**: `Phase16PartAStabilityAndSecurityTest` and `CriticalPathSmokeTest`.

## Part B — Notifications (Admin Telegram/In-App + Student Web Push)
- [ ] Admin `NotificationEvent` entity, `NotificationService` (`IN_APP` + `TELEGRAM`), `AdminNotificationController`, async event hooks, header bell & settings panel.
- [ ] Student Web Push (`static/sw.js`, VAPID encryption, push subscription entity, per-student reminder settings, `@Scheduled` 5-min reminder worker with quiet hours, 3-day ignore cap, restart idempotency, mute switch, and iPhone Home Screen guide).
- [ ] Part B mocked Telegram & Web Push tests + full `mvn clean test` + single PR with green CI.
