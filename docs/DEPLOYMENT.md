# Staging & Production Deployment Guide

This document provides a comprehensive operational guide for deploying, managing, and maintaining the **A/L Learning Platform** on a staging or production server using Docker and Docker Compose.

---

## 1. Architecture Overview

```
                        [ Internet / Client Browser ]
                                     |
                                     v (Port 80 / 443 HTTPS)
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
1. **Frontend (`al_frontend_staging`)**:
   - Built with Vite + React 19 + Tailwind CSS.
   - Served via Nginx Alpine container.
   - Includes SPA fallback routing, gzip compression, and security headers (`X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy`).
   - Reverse proxies `/api/` and `/actuator/health` to the backend container.
2. **Backend (`al_backend_staging`)**:
   - Packaged with Eclipse Temurin OpenJDK 21 on Alpine Linux.
   - Runs as an unprivileged non-root user (`appuser`).
   - Applies automated schema migrations via Flyway on startup.
   - Enforces sliding-window rate limiting on authentication and contact endpoints.
   - Connects to external services (PayHere payment gateway, Bunny.net Stream CDN, SMTP email).
3. **Database (`al_postgres_staging`)**:
   - PostgreSQL 16 Alpine.
   - Persisted on Docker volume `pgdata`.
   - **Port 5432 is strictly internal** and never exposed to the host machine for defense-in-depth.
4. **Storage Volume (`video_notes`)**:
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
| **Spring Profiles & URLs** | | | |
| `SPRING_PROFILES_ACTIVE` | No | `staging` | Activates `application-staging.yml` profile |
| `APP_PUBLIC_BACKEND_URL` | **Yes** | `https://api.yourdomain.com` | Publicly reachable backend URL used by PayHere webhook callback |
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
| `TRUSTED_PROXY_HOPS` | No | `1` | Trusted reverse-proxy hop count for real client IP. `0` = local dev, no proxy (ignores `X-Forwarded-For`). `1` = nginx only (staging default). Set to `2` when a TLS proxy (Caddy, Traefik) is added in front of nginx. |
| `AUTH_LOGIN_RATE_LIMIT_PER_HOUR` | No | `10` | Max failed/attempted logins per IP per hour |
| `AUTH_REGISTER_RATE_LIMIT_PER_HOUR` | No | `5` | Max registration attempts per IP per hour |
| `AUTH_FORGOT_PASSWORD_RATE_LIMIT_PER_HOUR`| No | `5` | Max password reset requests per IP per hour |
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

3. **Make backup scripts executable:**
   ```bash
   chmod +x scripts/backup-db.sh scripts/restore-db.sh
   ```

4. **Build and start services:**
   ```bash
   docker compose -f docker-compose.staging.yml up --build -d
   ```
   *(Or `docker-compose -f docker-compose.staging.yml up --build -d` depending on system)*

5. **Verify deployment health:**
   ```bash
   # Check running containers
   docker compose -f docker-compose.staging.yml ps

   # Check backend health endpoint
   curl http://localhost:8080/actuator/health
   # Expected output: {"status":"UP"}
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

## 7. Database Backup and Restore

### Automated Backups
Run the backup script:
```bash
./scripts/backup-db.sh
```
- Performs a custom compressed binary dump (`pg_dump -Fc`).
- Files are saved in `backups/backup_YYYYMMDD_HHMMSS.dump`.
- Retains the latest 14 backups automatically and prunes older ones.

### Scheduling Daily Backup via Cron
Edit the root or deployment user's crontab:
```bash
crontab -e
```
Add the following line to run daily at 02:00 AM UTC:
```cron
0 2 * * * /opt/al-learning-platform/scripts/backup-db.sh >> /var/log/al_learning_backup.log 2>&1
```

> [!IMPORTANT]
> **Offsite Storage Recommendation:**
> Backups stored on the same server are vulnerable to hardware failure or VPS termination. Sync the `backups/` directory offsite (e.g., to an AWS S3 bucket, Google Cloud Storage, or Backblaze B2) using tools like `rclone` or `aws-cli`:
> ```bash
> rclone sync /opt/al-learning-platform/backups remote-s3:my-al-backups/
> ```

### Restoring from a Backup
To restore a database dump:
```bash
./scripts/restore-db.sh backups/backup_20261120_120000.dump
```
The script will ask for interactive confirmation (`y/N`) before dropping and restoring schema objects.

---

## 8. Pre-Launch Checklist

Before directing real students and payment transactions to the platform:

- [ ] **DNS & HTTPS/SSL**:
  - Point your domain A/CNAME records to the server IP.
  - Set up TLS/SSL certificates using Let's Encrypt / Certbot or an upstream reverse proxy (e.g. Cloudflare, Traefik, or Caddy) proxying to port 80.
- [ ] **PayHere Live Credentials**:
  - Change `PAYHERE_MODE` to `live` in `.env`.
  - Replace sandbox Merchant ID and Merchant Secret with production PayHere credentials.
  - Verify `APP_PUBLIC_BACKEND_URL` matches your public domain so PayHere can deliver webhook notifications (`/api/payments/payhere/notify`).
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
