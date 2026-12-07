# Staging & Production Deployment Guide

This document provides a comprehensive operational guide for deploying, managing, and maintaining the **A/L Learning Platform** on a staging or production server using Docker and Docker Compose.

---

## 1. Architecture Overview

```
                        [ Internet / Client Browser ]
                                     |
                                     v (Port 80 / 443 HTTPS)
                     +-------------------------------+
                     |       Caddy (TLS Proxy)       |
                     |  - Automatic HTTPS / ACME     |
                     |  - Only service exposing 80/443|
                     |  - Proxies to frontend:80     |
                     +---------------+---------------+
                                     |
                              http://frontend:80
                                     |
                                     v
                     +-------------------------------+
                     |        Nginx (Frontend)       |
                     |  - Serves static SPA build    |
                     |  - Gzip compression & headers |
                     |  - Reverse-proxies /api/      |
                     +---------------+---------------+
                                     |
                          http://backend:8080
                                     |
                                     v
                     +-------------------------------+
                     |     Spring Boot (Backend)     |
                     |  - Java 21 / Spring Boot 4    |
                     |  - In-memory rate limiting    |
                     |  - Flyway schema migrations   |
                     |  - Actuator health endpoint   |
                     +-------+---------------+-------+
                             |               |
               (Internal DB) |               | (Persistent Volume)
                             v               v
             +--------------------+   +-----------------------+
             |   PostgreSQL 16    |   | Named Volume:         |
             |   - Port 5432      |   | `video_notes`         |
             |     (Unpublished)  |   | /app/uploads/video-   |
             |   - Named Volume   |   | notes                 |
             |     `pgdata`       |   +-----------------------+
             +--------------------+
```

### Components
1. **Caddy (`al_caddy_staging`)**:
   - Official `caddy:2-alpine` container configured via `Caddyfile`.
   - **Only service publishing host ports (`80` and `443`)**.
   - Terminates HTTPS automatically using `DOMAIN` and `ACME_EMAIL` (or Caddy's internal CA when `DOMAIN=localhost`).
   - Persists certificates and state in Docker volumes `caddy_data` and `caddy_config`.
2. **Frontend (`al_frontend_staging`)**:
   - Built with Vite + React 19 + Tailwind CSS, served via Nginx Alpine (internal only, no host ports).
   - Includes SPA fallback routing, gzip compression, and security headers (`X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy`).
   - Reverse proxies `/api/` and `/actuator/health` to the backend container.
3. **Backend (`al_backend_staging`)**:
   - Packaged with Eclipse Temurin OpenJDK 21 on Alpine Linux (internal only, no host ports).
   - Runs as an unprivileged non-root user (`appuser`).
   - Applies automated schema migrations via Flyway on startup.
   - Enforces sliding-window rate limiting on authentication and contact endpoints (`TRUSTED_PROXY_HOPS=2` for `Caddy -> nginx -> backend`).
   - Connects to external services (PayHere payment gateway, Bunny.net Stream CDN, SMTP email).
4. **Database (`al_postgres_staging`)**:
   - PostgreSQL 16 Alpine, persisted on Docker volume `pgdata`.
   - **Port 5432 is strictly internal** and never exposed to the host machine for defense-in-depth.
5. **Storage Volume (`video_notes`)**:
   - Docker volume mounted at `/app/uploads/video-notes` to store optional PDF lecture notes attached to video products.

---

## 2. Environment Variables Reference

Create a `.env` file in the repository root by copying `.env.example`:

```bash
cp .env.example .env
```

| Variable Name | Required | Default / Example | Purpose / Source |
| :--- | :---: | :--- | :--- |
| **Database Configuration** | | | |
| `POSTGRES_DB` | No | `al_learning` | Database name created inside PostgreSQL container |
| `POSTGRES_USER` | No | `al_admin` | Database username |
| `POSTGRES_PASSWORD` | **Yes** | *(Strong password)* | Database password (must be set in `.env`) |
| **Spring Profiles, Caddy TLS & URLs** | | | |
| `DOMAIN` | **Yes** | `yourdomain.com` (or `localhost`) | Domain served by Caddy. Use `localhost` for local testing with Caddy internal TLS |
| `ACME_EMAIL` | **Yes** | `admin@yourdomain.com` | Email address used by Caddy for Let's Encrypt / ACME certificates |
| `SPRING_PROFILES_ACTIVE` | No | `staging` | Activates `application-staging.yml` profile |
| `APP_PUBLIC_BACKEND_URL` | **Yes** | `https://yourdomain.com` | Public URL PayHere calls for payment notifications. Must be the **same domain Caddy serves** (`https://${DOMAIN}`); there is no separate `api.` subdomain, because Caddy proxies `/api/*` through nginx to the backend. Webhook path: `/api/payments/webhook` |
| `APP_PUBLIC_FRONTEND_URL`| **Yes** | `https://yourdomain.com` | Public frontend URL used for email verification links, password resets, and PayHere return redirects |
| `CORS_ALLOWED_ORIGINS` | No | `https://yourdomain.com` | Comma-separated CORS allowed origins |
| **Security & JWT** | | | |
| `JWT_SECRET` | **Yes** | *(64-hex char secret)* | 256-bit secret key used to sign JWT tokens. In staging profile, app will **fail to start** if this is missing |
| `JWT_EXPIRATION_MS` | No | `86400000` (24 hours) | JWT token lifespan in milliseconds |
| **Email (SMTP)** | | | |
| `SMTP_HOST` | **Yes** | `smtp.gmail.com` | SMTP relay server host |
| `SMTP_PORT` | No | `587` | SMTP port (587 for STARTTLS) |
| `SMTP_USERNAME` | **Yes** | `user@yourdomain.com` | SMTP authentication username / account |
| `SMTP_PASSWORD` | **Yes** | `app-specific-password` | SMTP authentication password or app password |
| `SMTP_FROM` | No | `noreply@yourdomain.com` | "From" sender email address |
| `SMTP_AUTH` | No | `true` | Enable SMTP authentication |
| `SMTP_STARTTLS` | No | `true` | Enable STARTTLS encryption |
| **PayHere Payment Gateway** | | | |
| `PAYHERE_MERCHANT_ID` | **Yes** | `1234567` | PayHere Merchant ID from PayHere merchant portal |
| `PAYHERE_MERCHANT_SECRET`| **Yes** | `your_secret` | PayHere Merchant Secret from PayHere portal |
| `PAYHERE_MODE` | No | `sandbox` (or `live`) | Payment processing mode |
| **Bunny.net Stream** | | | |
| `BUNNY_STREAM_LIBRARY_ID`| **Yes** | `811874` | Bunny Stream Video Library ID |
| `BUNNY_STREAM_TOKEN_KEY` | **Yes** | `token-key` | Token authentication key for signed playback URLs |
| `BUNNY_STREAM_API_KEY` | **Yes** | `api-key` | Bunny Stream API Key for video management |
| `BUNNY_STREAM_HOSTNAME`| No | `iframe.mediadelivery.net` | Bunny player embed hostname |
| `BUNNY_STREAM_TOKEN_EXPIRES_IN_SECONDS` | No | `86400` | Expiration time for signed video playback tokens |
| **Rate Limiting (Requests/Hour)** | | | |
| `TRUSTED_PROXY_HOPS` | No | `2` | Trusted reverse-proxy hop count for real client IP. `0` = local dev, no proxy. `1` = nginx only. `2` = `Caddy -> nginx -> backend` (staging default). |
| `LOGIN_RATE_LIMIT_PER_HOUR` | No | `15` | Max failed/attempted logins per IP per hour |
| `REGISTER_RATE_LIMIT_PER_HOUR` | No | `10` | Max registration attempts per IP per hour |
| `FORGOT_PASSWORD_RATE_LIMIT_PER_HOUR` | No | `5` | Max password reset requests per IP per hour |
| `CONTACT_RATE_LIMIT_PER_HOUR` | No | `5` | Max contact form submissions per IP per hour |
| **Storage** | | | |
| `STORAGE_VIDEO_NOTES_DIR` | No | `/app/uploads/video-notes` | Directory for uploaded PDF note attachments |
| **AI Integration & Safety Valves** | | | |
| `AI_PROVIDER` | No | `openai_compatible` | Provider type (`openai_compatible` or `mock`) |
| `AI_BASE_URL` | If using real AI | `https://api.openai.com/v1` | LLM endpoint URL |
| `AI_API_KEY` | If using real AI | `sk-...` | LLM API token |
| `AI_MODEL` | No | `gpt-3.5-turbo` | LLM model identifier |
| `AI_ENABLED` | No | `true` | Global AI kill switch |
| `AI_GLOBAL_DAILY_CALL_CAP` | No | `200` | Global daily maximum LLM invocation cap |
| `AI_DAILY_CAP_TIMEZONE` | No | `Asia/Colombo` | Timezone for resetting daily call quota |
| `AI_STUDENT_FEATURES_ENABLED` | No | `false` | Enable/disable student-facing interactive AI features |
| **Commerce & Delivery** | | | |
| `DELIVERY_FLAT_FEE` | No | `350.00` | Flat delivery fee in LKR for physical goods |
| `DELIVERY_FREE_THRESHOLD` | No | `0.00` | Minimum order subtotal for free shipping (0.00 = disabled) |
| **Scheduled-Job Locking (see [Running Multiple Instances](#9-running-multiple-instances))** | | | |
| `SCHEDULER_LOCK_DEFAULT_AT_MOST_FOR` | No | `PT10M` | Fallback maximum lock time for scheduled jobs |
| `SCHEDULER_LOCK_ORDER_EXPIRY_AT_MOST_FOR` / `_AT_LEAST_FOR` | No | `PT5M` / `PT30S` | Lock times for the order-expiry job |
| `SCHEDULER_LOCK_GENERATION_CLEANUP_AT_MOST_FOR` / `_AT_LEAST_FOR` | No | `PT10M` / `PT30S` | Lock times for the stuck question-generation job cleanup |
| `SCHEDULER_LOCK_STUDY_SESSION_CLEANUP_AT_MOST_FOR` / `_AT_LEAST_FOR` | No | `PT10M` / `PT1M` | Lock times for the study-session expiry job |

---

## 3. First-Time Setup on a Fresh Server

### Prerequisites
- Ubuntu 22.04+ (or Debian / RHEL)
- Docker Engine 24+ and Docker Compose v2+
- Git

### Step-by-Step Installation

1. **Clone repository onto server:**
   ```bash
   git clone <repository-url> /opt/al-learning-platform
   cd /opt/al-learning-platform
   ```

2. **Configure environment:**
   ```bash
   cp .env.example .env
   nano .env
   ```
   *Make sure to generate a secure `POSTGRES_PASSWORD` and a 64-character random `JWT_SECRET`:*
   ```bash
   # Generate random 64-character hex key for JWT_SECRET:
   openssl rand -hex 32
   ```

3. **Make scripts executable:**
   ```bash
   chmod +x scripts/backup-db.sh scripts/verify-backup.sh scripts/restore-db.sh scripts/smoke-test.sh scripts/check-secrets.sh
   ```

4. **Build and start services:**
   ```bash
   docker compose -f docker-compose.staging.yml up --build -d
   ```
   *(Or `docker-compose -f docker-compose.staging.yml up --build -d` depending on system)*

5. **Verify deployment health and smoke test:**
   ```bash
   # Check running containers
   docker compose -f docker-compose.staging.yml ps

   # Run full smoke test against Caddy HTTPS proxy (default BASE_URL=https://localhost)
   BASE_URL=https://localhost ./scripts/smoke-test.sh
   # Expected: PASS lines for /actuator/health (status-only), /, /api/subjects, /api/admin/dashboard (401), and closed ports 5432/8080
   ```

---

## 4. Updating the Deployment

When deploying new code or updates:

1. **Perform an immediate database backup first:**
   ```bash
   ./scripts/backup-db.sh
   ```

2. **Pull the latest code:**
   ```bash
   git pull origin main
   ```

3. **Rebuild and restart containers:**
   ```bash
   docker compose -f docker-compose.staging.yml up --build -d
   ```

4. **Monitor startup and logs:**
   ```bash
   docker compose -f docker-compose.staging.yml logs -f backend
   ```
   Flyway will automatically detect and apply any new database migrations during backend initialization.

---

## 5. Viewing Logs

View logs in real time using Docker Compose:

- **All services:**
  ```bash
  docker compose -f docker-compose.staging.yml logs -f
  ```
- **Backend only:**
  ```bash
  docker compose -f docker-compose.staging.yml logs -f backend
  ```
- **Frontend / Nginx only:**
  ```bash
  docker compose -f docker-compose.staging.yml logs -f frontend
  ```
- **PostgreSQL only:**
  ```bash
  docker compose -f docker-compose.staging.yml logs -f postgres
  ```

---

## 6. Database Migrations

Database migrations are managed automatically by **Flyway**.
- SQL migration scripts are located in `backend/src/main/resources/db/migration/`.
- On application boot with the `staging` profile, Flyway connects to PostgreSQL and applies pending migrations sequentially.
- If a migration fails, the backend halts immediately, preserving database consistency.
- **Never modify existing migration scripts once applied.** Always add new versioned scripts (e.g., `V10__description.sql`).

---

## 7. Backup, Verification, and Restore

### Automated Backups
Run the backup script:
```bash
./scripts/backup-db.sh
```
- Performs a custom compressed PostgreSQL dump (`pg_dump -Fc`) saved as `backups/backup_YYYYMMDD_HHMMSS.dump`.
- Archives the uploaded `video_notes` volume (`/app/uploads/video-notes`) as `backups/video_notes_YYYYMMDD_HHMMSS.tar.gz`.
- Retains the latest 14 backups of each artifact automatically and prunes older ones.
- If `RCLONE_REMOTE` is set (e.g. `RCLONE_REMOTE=remote-s3:my-al-backups/`), copies the new backups offsite with `rclone`; otherwise skips with an informational message.

### Verifying Backups
Test that the latest backup is readable and actually restores cleanly into a throwaway PostgreSQL container:
```bash
./scripts/verify-backup.sh
```
- Checks readability of the latest `backup_*.dump` and `video_notes_*.tar.gz` (via `tar -tzf`).
- Starts a temporary `postgres:16-alpine` container, runs `pg_restore`, executes a sanity table-count query, cleans up the temporary container, and prints `PASS` (exit `0`) or `FAIL` (exit `1`).

### Scheduling Daily Backup & Weekly Verification via Cron
Edit the root or deployment user's crontab:
```bash
crontab -e
```
Add these lines (adjust `/opt/al-learning-platform` if your repo lives elsewhere):
```cron
# Daily backup at 02:00 AM UTC
0 2 * * * /opt/al-learning-platform/scripts/backup-db.sh >> /var/log/al_learning_backup.log 2>&1

# Weekly backup restore verification every Sunday at 03:00 AM UTC
0 3 * * 0 /opt/al-learning-platform/scripts/verify-backup.sh >> /var/log/al_learning_verify.log 2>&1
```

### Restoring from a Backup
To restore a database dump:
```bash
./scripts/restore-db.sh backups/backup_20261120_120000.dump
```
The script will ask for interactive confirmation (`y/N`) before dropping and restoring schema objects.

To restore uploaded `video_notes` files from a backup archive:
```bash
docker compose -f docker-compose.staging.yml exec -T backend \
  tar -xzf - -C /app/uploads/video-notes < backups/video_notes_20261120_120000.tar.gz
```

---

## 8. First Deploy & Pre-Launch Checklist

### First Deploy Checklist
- [ ] Point DNS `A`/`AAAA` records for `DOMAIN` to the server's public IP.
- [ ] Open firewall ports `80/tcp` and `443/tcp` only (keep `5432` and `8080` closed).
- [ ] Copy `.env.example` to `.env`, set `DOMAIN`, `ACME_EMAIL`, `APP_PUBLIC_FRONTEND_URL`, `APP_PUBLIC_BACKEND_URL`, `CORS_ALLOWED_ORIGINS`, `POSTGRES_PASSWORD`, `JWT_SECRET`, and `TRUSTED_PROXY_HOPS=2`.
- [ ] Run `./scripts/check-secrets.sh` to verify no real secrets are committed in tracked files.
- [ ] Start the stack: `docker compose -f docker-compose.staging.yml up -d --build`.
- [ ] Run `BASE_URL=https://${DOMAIN} ./scripts/smoke-test.sh` and confirm all checks print `PASS`.
- [ ] Run `./scripts/backup-db.sh && ./scripts/verify-backup.sh` and install the daily/weekly cron jobs.

### Pre-Launch Checklist

Before directing real students and payment transactions to the platform:

- [ ] **DNS & HTTPS/SSL**:
  - Confirm `DOMAIN` and `ACME_EMAIL` are set in `.env` and Caddy has issued a valid TLS certificate (`docker compose -f docker-compose.staging.yml logs caddy`).
- [ ] **PayHere Live Credentials**:
  - Change `PAYHERE_MODE` to `live` in `.env`.
  - Replace sandbox Merchant ID and Merchant Secret with production PayHere credentials.
  - Verify `APP_PUBLIC_BACKEND_URL` matches your public domain so PayHere can deliver webhook notifications (`/api/payments/webhook`); set it to `https://${DOMAIN}`, not an `api.` subdomain.
- [ ] **Bunny.net Stream Security**:
  - In Bunny.net dashboard, set **Allowed Referrers** to your domain (e.g. `yourdomain.com`, `*.yourdomain.com`) to prevent embedding videos on unauthorized sites.
- [ ] **Email Deliverability**:
  - Test sending an email verification and password reset.
  - Ensure SPF, DKIM, and DMARC DNS records are configured for your sending domain to prevent emails landing in spam.
- [ ] **Default Admin Credentials**:
  - If a default admin account was seeded, log in immediately and update the password.
- [ ] **Test Full User Journey**:
  - Register a new student account and verify email.
  - Purchase a sample video product using PayHere test or minimal live charge.
  - Confirm video plays via Bunny signed token.
  - Download attached PDF lecture notes to confirm attachment storage works.
- [ ] **Uptime & Health Monitoring**:
  - Point an external monitoring service (Uptime Kuma, BetterStack, Pingdom) to `https://yourdomain.com/actuator/health` to alert on downtime.

---

## 9. Running Multiple Instances

The staging compose file runs **one** backend container. The scheduled jobs are safe to run on more than one instance, but some other parts of the backend are not yet (see "Still per-instance" below). Don't add backend replicas until those are moved to shared storage.

### Scheduled jobs are locked across instances

Each `@Scheduled` job takes a [ShedLock](https://github.com/lukas-krecan/ShedLock) lock before it runs, so it runs on one instance at a time. Instances whose timers fire while another holds the lock skip that run.

| Job | Lock name | Schedule | `lockAtMostFor` | `lockAtLeastFor` |
| :--- | :--- | :--- | :--- | :--- |
| Expire unpaid orders, release reserved stock | `orderExpiry` | every minute | `PT5M` | `PT30S` |
| Fail stuck question-generation jobs (also once at startup) | `generationStuckJobCleanup` | every 2 minutes | `PT10M` | `PT30S` |
| Abandon overdue study sessions | `studySessionCleanup` | every 10 minutes | `PT10M` | `PT1M` |

- **`lockAtMostFor`**: how long the lock is kept if the instance holding it dies mid-run. Another instance can run the job after this. Keep it longer than the job's normal run time.
- **`lockAtLeastFor`**: the lock is held at least this long, even after a fast run, so instances whose clocks or timers differ by a few seconds don't run the same job back to back.

Order expiry has a second safeguard: it locks each order row (`SELECT ... FOR UPDATE`) and re-checks that the order is still `PENDING`, so stock is released once even if two runs overlap.

Question-generation jobs aren't scheduled. The instance that accepts the request runs the job. Its worker claims the job with a single conditional update (`PENDING` → `RUNNING`), so a job can't be processed twice.

### Lock table

Flyway migration `V24__create_shedlock_table.sql` creates the `shedlock` table in the application database, with one row per lock name. Lock times come from the database clock and are stored in UTC, so clock drift between application hosts doesn't matter.

To see who holds what:

```sql
SELECT name, locked_by, locked_at, lock_until FROM shedlock;
```

A lock is free when `lock_until` is in the past (UTC). To release a lock left by a crashed instance without waiting for `lockAtMostFor`:

```sql
UPDATE shedlock SET lock_until = timezone('utc', now()) WHERE name = 'orderExpiry';
```

Don't delete rows while the application is running. Each instance remembers the rows it has created and from then on only updates them, so a deleted row stops that job on that instance until it restarts.

### Configuration

Durations are ISO-8601 (`PT30S`, `PT5M`). The defaults suit the default schedules.

| Variable | Default |
| :--- | :--- |
| `SCHEDULER_LOCK_DEFAULT_AT_MOST_FOR` | `PT10M` |
| `SCHEDULER_LOCK_ORDER_EXPIRY_AT_MOST_FOR` | `PT5M` |
| `SCHEDULER_LOCK_ORDER_EXPIRY_AT_LEAST_FOR` | `PT30S` |
| `SCHEDULER_LOCK_GENERATION_CLEANUP_AT_MOST_FOR` | `PT10M` |
| `SCHEDULER_LOCK_GENERATION_CLEANUP_AT_LEAST_FOR` | `PT30S` |
| `SCHEDULER_LOCK_STUDY_SESSION_CLEANUP_AT_MOST_FOR` | `PT10M` |
| `SCHEDULER_LOCK_STUDY_SESSION_CLEANUP_AT_LEAST_FOR` | `PT1M` |

`app.scheduling.lock.enabled` can switch locking off. It exists for tests; leave it on in every deployment.

### Still per-instance (not safe to scale yet)

These keep their state in each instance's memory. With N instances, limits are effectively N times higher, and the state resets on restart.

| What | Where | Effect with N instances |
| :--- | :--- | :--- |
| Login, register and forgot-password rate limits | `AuthRateLimiter` | A client whose requests land on different instances gets up to N × the allowance |
| Contact form rate limit | `ContactRateLimiter` | Same as above |
| AI request pacing (`AI_MIN_INTERVAL_MS`) | `OpenAiCompatibleProvider` | Each instance paces itself, so the combined rate to the AI provider is up to N × the setting |
| Per-user cart lock | `CartServiceImpl` | Serialises one user's cart changes on one instance only |

The AI global daily cap and the per-user AI limits are counted in the shared database (`ai_usage_log`), but each call checks the count and then calls the provider, so concurrent calls can go slightly over the cap.

Question-generation jobs don't resume after a restart: a job that was queued or running on an instance that stops is marked `FAILED` by the cleanup job after `GEN_JOB_TIMEOUT_MINUTES` (30), and the admin starts it again.

**Recommended follow-up before scaling out:** move the rate limiters and AI pacing to a shared store. A PostgreSQL table with an atomic upsert would do this without new infrastructure. Enforce the AI daily cap with an atomic counter row, and add a database poller that claims `PENDING` generation jobs so they resume after a restart.

---

## 10. CI/CD (GitHub Actions)

### CI: `.github/workflows/ci.yml`
Runs on every pull request and on every push to `main`:

| Job | What it checks |
|-----|----------------|
| `backend` | `./mvnw -B verify` on Java 21. Tests use in-memory H2, so no database service is needed. Surefire reports are uploaded when it fails. |
| `frontend` | `npm ci`, `tsc -b`, `npm run build`, `npm run lint` (lint is non-blocking until the existing errors are fixed). |
| `docker-build` | Both images build (no push). |
| `compose-smoke` | Starts the full `docker-compose.staging.yml` stack with a throwaway `.env` generated from `.env.example`, then runs `scripts/smoke-test.sh` against `https://localhost`. |
| `secrets-check` | `scripts/check-secrets.sh`. |

`compose-smoke` copies `.env.example`, so keep that file committed and up to date.

### CD: `.github/workflows/cd.yml`
- **Trigger:** runs automatically when CI succeeds for a push to `main` (target: `staging`), or manually from **Actions → CD → Run workflow** with `staging` or `production`. A manual run refuses to continue unless CI passed for that commit.
- **publish-images:** pushes `ghcr.io/<owner>/al-learning-backend` and `ghcr.io/<owner>/al-learning-frontend`, tagged with the commit SHA and `latest`.
- **deploy:** connects over SSH and, in `DEPLOY_PATH`, runs `scripts/backup-db.sh`, then `git pull --ff-only origin main`, then `docker compose -f docker-compose.staging.yml up --build -d --wait`, then `scripts/smoke-test.sh`. The job fails if the smoke test fails. The backup is skipped only when Postgres isn't running yet (first deploy).

The server still builds images from source. Switching the compose file to pull the GHCR images is a planned follow-up.

### One-time GitHub setup
1. **Settings → Environments:** create `staging` and `production`. On `production`, add **Required reviewers** so production deploys wait for approval.
2. Add these **environment secrets** to each environment:

   | Secret | Required | Description |
   |--------|----------|-------------|
   | `DEPLOY_HOST` | Yes | Server hostname or IP |
   | `DEPLOY_USER` | Yes | SSH user that can run `docker` and owns the checkout |
   | `DEPLOY_SSH_KEY` | Yes | Private SSH key for `DEPLOY_USER` (add the public key to the server's `~/.ssh/authorized_keys`) |
   | `DEPLOY_PATH` | No | Checkout path on the server (default `/opt/al-learning-platform`) |
   | `DOMAIN` | Yes* | Public domain for the post-deploy smoke test. *Falls back to `DOMAIN` in the server's `.env`. |
   | `DEPLOY_SSH_KNOWN_HOSTS` | Recommended | Output of `ssh-keyscan <host>`, to pin the server's host key |

   Until `DEPLOY_HOST`, `DEPLOY_USER` and `DEPLOY_SSH_KEY` are set, the deploy job is skipped with a notice and doesn't fail. Images are still published.
3. The server needs the repo cloned at `DEPLOY_PATH` with a real `.env`, and the deploy user must be able to `git pull` (a read-only deploy key is enough for a private repo).
