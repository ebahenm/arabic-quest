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
- [x] **Admin Notifications (`IN_APP` + `TELEGRAM`)**: `NotificationEvent`, `AdminNotificationSettings`, `NotificationService`, `TelegramNotificationChannel` (silent skip with warning when `TELEGRAM_BOT_TOKEN` / `TELEGRAM_ADMIN_CHAT_ID` missing; bot token never logged), `AdminNotificationController`, async event hooks (`EPISODE_PASSED` 1/pass, `WRITTEN_ANSWER_SUBMITTED`, `COURSE_COMPLETED`, `STUDENT_INACTIVE`, `GENERATION_JOB_FAILED`, `SYSTEM_HEALTH_ALERT`), header bell (`admin-notification-bell.js`), and Settings/BotFather panel (`admin-notifications-panel.js`).
- [x] **Student Reminders & Web Push**: Vetted `nl.martijndwars:web-push` + `bcprov-jdk18on` with VAPID (`VAPID_PUBLIC_KEY` / `VAPID_PRIVATE_KEY`), `static/sw.js`, `static/student-push.js` (explicit user-gesture opt-in, mute switch, iPhone "Add to Home Screen" guide, in-app banner fallback), `StudentPushSubscription` (auto-deletes `404`/`410` endpoints), `StudentReminderSettings`, and `@Scheduled` 5-minute `StudentReminderSchedulerService` (max 1/day when inactive today, quiet hours, timezone/days, 3-day ignore stop, restart-safe `lastReminderAt`, non-sensitive payloads).
- [x] **Part B Tests**: `Phase17PartBNotificationsAndPushTest` covering event creation, async failure isolation, token redaction, 403 guards, real RFC 8291 VAPID push + 404/410 cleanup, quiet hours, restart idempotency, 3-day ignore cap, and mute.

---

Branch: `feature/neon-ux-transitions-and-qa`

## Part A — Easy-to-Use Admin Console
- [x] **Home Dashboard & Navigation**: `AdminWorkspaceService`, `AdminWorkspaceController`, `admin-home-dashboard.js` ("Needs attention" 1-click cards), `admin-nav-ux.js` (Home/Students/Courses/Quiz Bank/Payments/Health-Settings navigation, breadcrumbs, global search across students & episodes, `?` keyboard shortcuts modal, Undo toasts & confirm guardrails).
- [x] **Student 360 & Course-Grouped Overrides**: `StudentAdminNote`, `student-360-and-overrides.js` (earned/paid/owed/prepaid, passed episodes, last activity, timeline, private admin notes, 1-click actions, and course-filtered collapsible Per-Student Episode Access Overrides).
- [x] **Quiz Workflows, Live `%` & Review Inbox**: `AdminReviewQueueService`, `quiz-queue-and-inbox.js` ("Generate quizzes for the next 5 episodes" queue + status board, plain-language `% • Stage` progress, unified Review Inbox with approve/reject, "Approve all safe items", Undo toast, and `j`/`k` navigation), plus plain-language stage labels in `generation-job-ui.js`.
- [x] **Runtime Toggles & Transcript Matching**: `RuntimeSetting`, `RuntimeSettingsService`, `runtime-settings-panel.js` (read-only non-secret config + live DB toggles for auto-generation & reminders without redeploy), and exact YouTube video ID prioritization across courses in `TranscriptController.matchEpisode`.
- [x] **Part A Tests**: `Phase18PartAAdminUxTest` (102/102 tests passing, 0 failures).

## Part B — Student Experience Upgrades
- [x] **Home / "My Journey" & Motivation**: `StudentGoalProfile`, `StudentBadgeAward`, `StudentJourneyService`, `StudentJourneyController` (`/api/student/journey`, `/api/student/journey/weekly-goal`), and `static/student-journey.js` ("Continue Episode N" resume card, SVG per-course progress rings, passed timeline, streak counter, student-chosen weekly goal, cosmetic Badges view, and Favorites view).
- [x] **Learning Value & Friendly Fail**: `StudentEpisodeNote`, `/api/student/episodes/{id}/recap` (post-pass "What you learned" from approved `evidence`, zero AI calls), `/api/student/episodes/{id}/notes` (private per-student notes), `QuizResultResponse.reviewTimestamps` (non-answer re-watch timestamps on fail), and `static/student-learning-extras.js`.
- [x] **Installable PWA**: Static-shell-only `static/sw.js` (never caches `/api/**`), `static/offline.html`, and `static/student-pwa-install.js` (`beforeinstallprompt` + iPhone Safari instructions).
- [x] **Part B Tests**: `Phase19PartBStudentExperienceTest` (105/105 tests passing, 0 failures).

## Part C — Fancy Lightweight Transitions (Student & Admin)
- [x] **Motion System & Micro-Interactions**: `static/motion.css` (CSS duration/easing variables, strictly `transform`/`opacity`-only transitions, `@media (prefers-reduced-motion: reduce)`, card press/hover, animated tab indicator, toast/modal enter, opacity-only skeleton loaders, lightweight `<5 KB` pass celebration, `:focus-visible` outlines, `44px` mobile tap targets, `0px` horizontal overflow via `overflow-x: clip`) and `static/motion.js` (`TurathtonaMotion`: `startViewTransition` with fade fallback, `animateCountUp`, `celebratePass`, `bindTabIndicator`), wired into `static/index.html` and `private-hq/admin.html`.
- [x] **Part C Tests**: `Phase20PartCMotionAndComplianceTest` (107/107 tests passing, 0 failures).

## Part D — Documentation, Accessibility & Final QA
- [x] **Docs & Runbook**: Updated `README.md`, created `docs/RUNBOOK.md` (site-down recovery, Render logs, Neon quota check, redeploy, backup export & restore), created `CHANGELOG.md`, and expanded `docs/MOBILE_TEST_CHECKLIST.md` for Samsung Internet & iPhone Safari (`360px–430px`).
- [x] **Accessibility & QA**: Verified `:focus-visible` states, `44px` mobile tap targets, `overflow-x: clip`, `prefers-reduced-motion`, zero `innerHTML`, and `<300`-line modular files across all new code.
- [x] **Final Verification**: `mvn clean test` (107/107 tests passing, 0 failures).

---

Branch: `feature/multi-course-modes-and-teen-ux`

## Parts 1–4 — Multi-Course Quiz Fixes, Completion Modes, Playback Position & Teen UX
- [x] **Part 1 — 2nd Playlist Quizzes & Course-Filtered Quiz Bank**: `PipelineModelRouter` + `GenerationJobService` + `AutoQuizGenerationService` automatically select DeepSeek as default writer when `DEEPSEEK_API_KEY` is configured and `ANTHROPIC_API_KEY` is unset; `CourseService` initializes `Quiz` records cleanly for all imported/resynced playlist episodes; `private-hq/pages/quiz-bank-course-filter.js` isolates Quiz Bank, Episode Search, Transcript Upload, and Next-5 Queue by selected course.
- [x] **Part 2 — Flexible Course Completion Modes**: Added nullable `playlists.completion_mode` (`QUIZ_AND_REFLECTION`, `REFLECTION_ONLY`, `WATCH_ONLY`), `CourseCompletionModeService`, `CourseCompletionModeController`, `private-hq/pages/course-completion-mode-ui.js`, and `static/student-completion-modes.js` with idempotent reward & course-bonus awarding and zero `"Quiz not ready yet"` messages for non-MCQ courses.
- [x] **Part 3 — Saved Playback Position Indicator**: `static/student-playback-position.js` displays `"Saved at MM:SS"` / `"Resuming from MM:SS"` below the YouTube player on pause/leave/re-open with automatic seek to `lastPositionSeconds` and a `"Start from 0:00"` reset button while keeping the anti-cheat watch-credit counter hidden.
- [x] **Part 4 — Mobile Hero Fix & Teen-Friendly Student Polish**: `static/teen-ux.css` & `static/teen-ux.js` stack `.landing-artwork-col` cleanly above the emblem/title on `360px–430px` phones (zero artwork overlap, `0px` overflow) and add `transform`/`opacity`-only reactive card feedback, streak glow, and encouraging mini-toasts honoring `prefers-reduced-motion`.
- [x] **Tests**: `Phase21MultiCourseModesAndTeenUxTest`.

---

## Starlit Journey Design Upgrade (5 Phases)
- [x] D1 Design foundation (`feature/design-1-foundation`, PR #34 merged)
- [x] D2 Student home and catalog (`feature/design-2-student-home-catalog`, PR #35 merged)
- [x] D3 Episode page and quiz experience (`feature/design-3-episode-quiz`, PR #36 merged)
- [x] D4 Admin polish (`feature/design-4-admin-polish`, PR #37 merged)
- [x] D5 QA and docs (`feature/design-5-qa-and-docs`)
