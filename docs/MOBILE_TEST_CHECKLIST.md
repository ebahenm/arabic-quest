# Mobile Watch Tracking Test Checklist

Manual QA checklist for verifying watch-time tracking, resume playback, and player resilience on mobile devices (especially Samsung Internet on Android and iOS Safari).

## Preconditions
- Test with a **regular student account** (`ROLE_STUDENT`, not beta/admin) and an **admin/beta account**.
- Use an episode with duration >= 30 minutes that is not yet passed.

## 1. Normal Playback & Role-Aware Progress Bar
- [ ] **Student view**: Play the episode for 15–30 seconds. Confirm the progress bar fills smoothly and the label shows only short states (`Watching`, `Paused`, `Quiz unlocked`) with **no numeric clock or percentage**.
- [ ] **Admin / Beta view**: Open the same episode on `/beta` or as admin. Confirm numeric clock (`mm:ss / mm:ss (pct%)`) is still displayed.
- [ ] **Seeking**: Drag the scrubber forward by 3+ minutes. Confirm progress bar does **not** jump ahead and seeking earns 0 watch credit.
- [ ] **2x speed**: Switch playback speed to 1.5x or 2x for 20 seconds. Confirm watch progress advances at the real played pace without being dropped as seeking.

## 2. Fullscreen & Orientation Rotation
- [ ] Enter **fullscreen** playback and play for 20+ seconds. Confirm watch progress continues advancing (or if the browser blocks fullscreen player state, a clear inline notice prompts to exit fullscreen).
- [ ] **Rotate** the device between portrait and landscape while playing. Confirm playback does not reset to 0:00 and accumulated watch seconds are preserved.

## 3. Lock Screen & Switching Apps
- [ ] Play for 15 seconds, then **lock the phone screen** for 30 seconds.
  - Confirm pending seconds before locking are flushed (`keepalive` / `sendBeacon`).
  - Confirm locked-screen time is **not** credited when unlocking.
  - Confirm a notice reminds the student to keep the screen unlocked and press Play.
- [ ] Play for 15 seconds, then **switch to another app** for 20 seconds and return.
  - Confirm pre-switch watch seconds are saved.
  - Confirm background time is **not** credited.

## 4. Refresh & Resume Playback
- [ ] Play to ~01:30, then **refresh the page** (or close and reopen the tab).
- [ ] Reopen the same episode. Confirm:
  - Previously credited watch progress is intact.
  - The YouTube player starts near the saved resume position (~01:30), not 0:00.

## 5. Slow / Flaky Network & Retry
- [ ] Throttle network to Slow 3G (or toggle Airplane Mode for 15 seconds while playing, then reconnect).
- [ ] Confirm failed heartbeat seconds are **retained** and retried once the connection returns (up to the 90s per-heartbeat server cap).
- [ ] Block `https://www.youtube.com/iframe_api` in DevTools (or test on a blocked/offline network) and open an episode:
  - Confirm the page does **not** navigate back to the course list.
  - Confirm an inline error box appears with **Retry** and **"Open on YouTube"** buttons.
  - Confirm a sanitized error entry is logged via `POST /api/student/client-errors` (message + browser only, no personal data).

## 6. Samsung Internet (Android) Specific Checks
- [ ] Open the portal in **Samsung Internet** on an Android device.
- [ ] Tap an episode from the syllabus list: confirm it opens the episode view cleanly without bouncing back to the course list.
- [ ] Play for 30+ seconds with screen on, rotate, pause, and refresh: confirm watch time persists and resumes from the last position.
- [ ] Confirm no JS syntax errors in remote DevTools console (`chrome://inspect`).

## 7. Student Journey, Badges, Notes, PWA & Motion (`360px–430px`)
Test at `360px` (Samsung Galaxy S), `375px` (iPhone SE/mini), `390px` (iPhone 14/15), and `430px` (iPhone Pro Max):
- [ ] **0px horizontal overflow / 0px overlap** on Catalog ("My Journey"), Course Syllabus, Episode Player, Quiz, and Admin Console.
- [ ] **My Journey**: Tap **Resume Episode** on the Continue card — confirm video opens and resumes near the saved position.
- [ ] **Streak & Weekly Goal**: Change the weekly goal dropdown (`1–10 eps/week`), reload, and confirm it persists.
- [ ] **Badges & Favorites**: Switch between `Timeline`, `Badges`, and `Favorites` sub-tabs — confirm earned badges highlight cleanly and Favorites open the episode.
- [ ] **Private Notes & Post-Pass Recap**: Save a private note on an episode, reload, confirm it persists; after passing, confirm **What You Learned** recap appears with clickable timestamp jumps.
- [ ] **Friendly Fail Timestamps**: On a failed quiz attempt, confirm cooldown timer + encouragement + clickable re-watch timestamps appear and **never** reveal any answer.
- [ ] **PWA Install & Offline**:
  - Android / Samsung Internet: confirm "Add to Home Screen" banner appears and can be dismissed.
  - iPhone Safari: confirm Share → "Add to Home Screen" instructions appear cleanly.
  - Enable Airplane Mode and reload: confirm `offline.html` appears cleanly with a working **Try Again** button (and API responses are never cached).
- [ ] **Accessibility & Reduced Motion**:
  - Confirm all interactive buttons/toggles meet `>= 44px` tap height on phones and have clear `:focus-visible` outlines.
  - Enable **Reduce Motion** in OS settings: confirm View Transitions, count-ups, and pass celebration particles are disabled immediately.
- [ ] **Admin Console on Phone**: Open Home, Students (Student 360 + course-grouped Episode Overrides), Quiz Bank (Next-5 Queue + Review Inbox), and Health / Settings (Runtime Toggles) on `360px–430px` — confirm clean stacking and no clipped buttons.

## 8. Starlit Journey Final Phone QA (Samsung Internet & iPhone Safari)
Test on a Samsung Android phone (Samsung Internet / Chrome) and an iPhone (Safari) at `360×800`, `390×844`, and `430×932`:
- [ ] **Landing Page**: Confirm the scholar artwork sits cleanly in its rounded top frame with **no dark overlay** and **>= 16px gap** above the gold emblem, title, subtitle, and `Sign in` button (zero overlap, `0px` horizontal overflow).
- [ ] **Course Catalog & Student Home**: Confirm **no empty rounded bar** appears under the header; verify `"Welcome back, <name>"`, cosmetic rank + XP bar, emoji avatar tap-to-switch, teal/violet/amber accent dots, **Constellation Progress** star rows, and zero occurrences of `"Master Arabic listening comprehension episode by episode."`.
- [ ] **Episode Theater & 1-by-1 Quiz**: Confirm rounded video theater frame, `"Saved at MM:SS"` / `"Resuming from MM:SS"` + `"Start from 0:00"` reset, one-question-at-a-time quiz with clickable progress stars and sticky Previous/Next/Submit bar, and live `"N / 40 words"` counter turning green at 40 words.
- [ ] **Admin Polish on Phone**: Toggle **Light / Dark Mode** in Admin header, reload, confirm theme persists; verify Home daily greeting + sparkline and clean stacking at `360px`.
- [ ] **Reduced Motion & Data Saver**: Turn on OS **Reduce Motion** (or browser Data Saver) — confirm twinkling stars stop/hide immediately and animations respect `prefers-reduced-motion`.

## 9. Student English Captions & Expand Mode
At `360×800`, `390×844`, and `430×932`, open an unlocked episode with translated captions:
- [ ] On Android Chrome, Samsung Internet and iPhone Safari, check for YouTube's native fullscreen button and `EN Captions: Off`. Record any device restrictions.
- [ ] On each device enter YouTube native fullscreen, play continuously for 30 seconds, then exit. Compare server-verified watch seconds before and after and inspect heartbeat requests. Record whether the counter kept rising, stalled or showed a warning. Verify playback and captions resume inline.
- [ ] Turn captions on. Confirm only the current 10-minute window loads, the caption text stays within two high-contrast lines, and `Machine-translated` is visible.
- [ ] Play across the 09:00 mark. Confirm the next window is fetched about one minute before the current window ends; pause and seek in both directions to confirm text follows the YouTube playback time.
- [ ] Turn captions off and reload. Confirm Off/On preference persists and no caption window is fetched while Off.
- [ ] With an episode that has no English captions, confirm `Request English captions` appears. Tap it once and confirm it records a request without starting translation or changing watch progress.
- [ ] Use `Expand with captions` on each device. Rotate both ways during playback. Verify visible video, synced captions, advancing heartbeats and reachable Close. Test desktop Escape and system fullscreen exit.
- [ ] On iPhone without element fullscreen, check CSS expansion, a one-time Home Screen tip and reopening from the Home Screen icon.
- [ ] Open on YouTube and return. External playback earns no credit. Request an unlock twice, check one pending entry on Admin Home, dismiss and resubmit. Approve and check quiz access with unchanged watch seconds and rewards.
- [ ] While expanded and playing, rotate portrait ↔ landscape. Confirm no page overflow, the player resizes, and the caption bar remains visible and easy to close.
