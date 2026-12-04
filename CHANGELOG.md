# Changelog

All notable changes to **Turathtona (`arabic-quest`)** are documented here.

## [Unreleased] — Neon UX, Transitions & QA (`feature/neon-ux-transitions-and-qa`)
### Added
- **Admin Console UX (Part A)**:
  - Dashboard Home ("Needs attention" 1-click cards for unread written answers, draft questions, failed jobs, inactive students, system health, and AI usage).
  - Simplified navigation (`Home`, `Students`, `Courses`, `Quiz Bank`, `Payments`, `Health / Settings`), breadcrumbs, global search (students & episodes), `?` keyboard shortcuts modal, Undo toasts, and confirm guardrails.
  - Student 360 View (earned, paid, owed/prepaid, passed episodes, last activity, activity timeline, private admin-only notes, 1-click actions) and course-grouped collapsible **Per-Student Episode Access Overrides**.
  - Next-5 episode quiz generation queue + live status board, plain-language `% • Stage` progress labels, unified Review Inbox with "Approve all safe items" and `j`/`k` navigation.
  - DB-stored runtime toggles (Auto-Generation & Student Reminders) without redeploying, plus read-only non-secret config view.
  - Exact YouTube video ID prioritization in `TranscriptController.matchEpisode` across multiple courses.
- **Student Experience Upgrades (Part B)**:
  - "My Journey" home hub: "Continue Episode N" resume card, SVG per-course progress rings, passed timeline, streak counter, student-chosen weekly goal, cosmetic Badges view (`student_badge_awards`), and Favorites view.
  - Post-pass "What you learned" recap built from approved `evidence` (zero AI calls), private per-episode Notes (`student_episode_notes`), and friendly fail screen with re-watch timestamp links (never revealing answers).
  - Installable PWA: static-shell-only `sw.js` (never caches `/api/**`), `offline.html`, and "Add to Home Screen" prompt with iPhone Safari instructions.
- **Motion & Accessibility (Part C & D)**:
  - Lightweight `motion.css` & `motion.js` (<5 KB) using `transform` and `opacity` only, View Transitions API with fade fallback, pass celebration, `prefers-reduced-motion` support, `:focus-visible` outlines, and `44px` mobile tap targets.
  - Operations `docs/RUNBOOK.md`, `CHANGELOG.md`, and expanded Samsung Internet / iPhone Safari QA checklist.

## [2026-12] — Carbon Stability & Notifications (PR #24)
- DB-optional startup & auto-recovery (`503` maintenance page when Neon Postgres is offline).
- Global sanitized error handler with correlation IDs, security headers (CSP/HSTS), rate limiting, and backups export (`JSON`/`CSV`).
- DeepSeek single-model fallback safety (`DRAFT` + `singleModel=true`).
- Admin In-App + Telegram notifications and Student Web Push daily reminders (VAPID, quiet hours, timezone, mute, 3-day ignore cap).

## [2026-11] — Neon DB Transfer Hotfix & Generator UX (PR #22, PR #23)
- Migrated legacy `episodes.transcript_text` into `episode_transcripts` and eliminated eager LOB selection from student/admin list queries.
- Fixed generator card status lines (`Promise.allSettled`), live progress bar, and student watch-note visibility.

## [2026-12] — Starlit Journey Design Upgrade (Phases D1–D5, PRs #34–#38)
- **D1 — Design Foundation (PR #34)**: Added `tokens.css`, `night-sky.css/js` (desert-night `.webp` assets, CSS twinkling stars, hero SVG dunes, reduced-motion/Data-Saver/low-CPU guards), `components.css`, `docs/DESIGN.md`, and fixed the empty rounded bar under the Course Catalog header.
- **D2 — Student Home & Catalog (PR #35)**: Added `"Welcome back"` greeting banner, cosmetic ranks (`Seeker`–`Sage`) + XP bar, emoji avatar & teal/violet/amber accent picker, per-course **Constellation Progress** star maps, thumbnail gradient overlays, and replaced the legacy fallback course description.
- **D3 — Episode & Quiz Experience (PR #36)**: Added rounded theater player card, presentation-only one-question-at-a-time quiz flow with progress stars & sticky nav (regression-tested unchanged submit payload), live `"N / 40 words"` reflection counter, and encouraging result screens.
- **D4 — Admin Polish (PR #37)**: Added calmer denser admin tokens, browser-persisted Dark/Light toggle, inline SVG icon sprite, daily greeting + mini SVG sparkline, and success toast micro-animations.
- **D5 — QA & Docs**: Added `360px` zero-overflow & accessibility guards, finalized `README.md`, `CHANGELOG.md`, `docs/DESIGN.md`, and `docs/MOBILE_TEST_CHECKLIST.md` for Samsung Internet & iPhone Safari.
