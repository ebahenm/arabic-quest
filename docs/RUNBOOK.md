# Turathtona Operations Runbook

Quick-reference guide for recovering from outages, checking Render & Neon health, redeploying, and restoring backups.

---

## 1. Site-Down Recovery Checklist

1. **Check `/actuator/health`**:
   - Open `https://turathtona.site/actuator/health`.
   - `200 OK` (`{"status":"UP","db":"UP"}`): App and database are healthy.
   - `503 Service Unavailable` or friendly maintenance page (`"We'll be back shortly"`): App booted cleanly, but Neon Postgres is unreachable or over quota.
   - `502` / timeout: Render free-plan service is cold-starting (wait 30–60s) or crashed during startup (check Render logs).
2. **Check Render Logs**:
   - Open [Render Dashboard](https://dashboard.render.com) → select `arabic-quest` web service → **Logs**.
   - Look for `ProdStartupValidator` (missing required env var), `DatabaseAvailabilityService` (Neon unreachable), or `OutOfMemoryError`.
   - Every API error returns an `X-Correlation-Id` header and `correlationId` JSON field — search that ID in Render logs.
3. **Check Neon Postgres Quota**:
   - Open [Neon Console](https://console.neon.tech) → **Billing / Usage**.
   - Verify **Network Transfer (5 GB/mo)** and **Compute Hours** are below 100%.
   - If over quota: upgrade plan or wait for monthly reset. Once Neon accepts connections again, Turathtona's background `DatabaseAvailabilityService` and `StartupBackgroundBootstrapService` auto-recover within 15–30 seconds **without needing a redeploy**.

---

## 2. Emergency Runtime Controls (No Redeploy Needed)

Sign in to Admin Command Center (`/<ADMIN_SECRET_PATH>-login`) → **Health / Settings** → **Runtime Controls & System Config**:
- **Pause Automatic Quiz Generation**: uncheck `Automatic quiz generation enabled` to immediately stop background AI calls.
- **Pause Daily Student Reminders**: uncheck `Daily student study reminders enabled` to pause Web Push / reminder ticks.
- Both toggles persist in PostgreSQL (`runtime_settings`) and take effect within 10 seconds.

---

## 3. Redeploying on Render

1. Push/merge fixes to `main` on GitHub.
2. Wait for **GitHub Actions CI** (`mvn clean test` + secret scan) to turn green.
3. Render auto-deploys `main` via `Dockerfile` (or click **Manual Deploy → Deploy latest commit** in Render Dashboard).
4. Verify `GET /actuator/health` returns `200 OK` and Admin **Health / Settings** shows healthy DB + AI usage.

---

## 4. Backup Export & Restore

### Exporting a Backup
1. Sign in as Admin → **Health / Settings** → **Backups & Data Export**.
2. Click **Download JSON Backup** (`GET /api/admin/backups/export?format=json`) or **Download CSV Backup** (`format=csv`).
3. Exports include courses, episodes, approved questions, student progress, rewards, payouts, and adjustments — **never** password hashes, secrets, or raw transcripts.

### Restoring Data
1. **Point-in-time DB recovery (preferred)**: In Neon Console → **Branches** → create a branch from a timestamp before the incident, verify data, and update `DATABASE_URL` in Render.
2. **From JSON/CSV export**:
   - Re-import courses via YouTube playlist URL in **Courses**.
   - Use **Admin Balance Adjustments** and **Per-Student Episode Overrides** to restore student earned/paid balances and unlocked episodes from the exported ledger.
   - Re-upload `.srt`/`.vtt` transcripts in **Courses** if needed.
