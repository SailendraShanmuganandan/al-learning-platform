# Scheduled and Background Job Audit (multi-instance safety)

SRS §18: the order-expiry job and the AI job processor must survive application
restarts and avoid double-processing across multiple instances.

Scheduling is enabled globally by `@EnableScheduling` in `BackendApplication`.
Async execution is enabled by `@EnableAsync` in `QuestionGenerationExecutorConfig`.
Before this change there was no cross-instance coordination: every instance ran
every `@Scheduled` method on its own timer.

## Scheduled jobs

| Job | Where | Frequency | What it does |
|-----|-------|-----------|--------------|
| Order expiry | `commerce/scheduler/OrderExpiryScheduler#runExpiryJob` → `OrderExpiryServiceImpl#expireOrdersAt` | `app.order.expiry-cron`, default every minute (`0 * * * * *`) | Finds `PENDING` orders past `expiresAt`, marks them `EXPIRED`, and releases reserved stock for `PHYSICAL_NOTE` items |
| Stuck generation-job cleanup | `learning/generation/scheduler/StuckJobCleanupScheduler#cleanupStuckJobs` | `app.generation.cleanup-cron`, default every 2 minutes; also once at startup (`@PostConstruct`) | Marks `RUNNING` jobs started, and `PENDING` jobs created, more than `app.generation.job-timeout-minutes` (30) ago as `FAILED` |
| Study-session expiry | `learning/service/StudySessionService#cleanupExpiredSessions` | `app.learning.study-session-cleanup-interval`, default every 10 minutes (fixed delay) | Marks `ACTIVE` sessions past start + duration + grace as `ABANDONED` |

### Order expiry

- **Idempotency / existing protection:** good at row level. The query
  `findExpiredPendingOrdersWithLock` uses `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`)
  and the loop re-checks `paymentStatus == PENDING` before expiring. A second
  instance blocks on the row locks, then sees `EXPIRED` rows filtered out by the
  query (it re-evaluates `WHERE payment_status = 'PENDING'` after the lock wait),
  so stock is released once.
- **Two instances today:** no double stock release, but both instances run the
  query every minute and serialise on the same row locks; one waits for the
  other's transaction. Wasted work and lock contention, not corruption.
- **After ShedLock:** only one instance runs per minute; the row lock and the
  status re-check stay as the second line of defence.

### Stuck generation-job cleanup

- **Idempotency:** mostly. It reads `RUNNING`/`PENDING` rows past the threshold
  and sets them `FAILED`. No row lock, so two instances can both load the same
  job and both write `FAILED` (same values, last write wins). Harmless today, but
  it can also overwrite a job that finished (`DONE`) between the read and the
  write. That window exists on a single instance too; the atomic claim below
  does not change it.
- **Startup run:** `@PostConstruct onStartup()` calls `cleanupStuckJobs()` on
  `this`, which bypasses the Spring proxy: no transaction, and no ShedLock lock.
  With N instances starting together, N cleanups run at once. The scheduled run
  2 minutes later covers the same ground, so the startup call is moved to an
  `ApplicationReadyEvent` listener that goes through the proxy (locked and
  transactional).
- **After ShedLock:** one instance at a time, including the startup run.

### Study-session expiry

- **Idempotency:** yes. It sets `ACTIVE` → `ABANDONED` only; a second run finds
  nothing. Two concurrent runs can both load the same session and both write
  `ABANDONED` (same result). A student's answer that completes the session at
  the same moment could be overwritten by a stale `ABANDONED` write; this race
  exists on one instance too and is not changed here.
- **Two instances today:** duplicate scans every 10 minutes; duplicate writes of
  the same value.
- **After ShedLock:** one instance at a time.

## Background (non-scheduled) work

| Path | Trigger | Multi-instance behaviour |
|------|---------|--------------------------|
| `QuestionGenerationAsyncService#processJobAsync` (`@Async("questionGenerationExecutor")`) | Called by `QuestionGenerationJobService#startJob` / `#startJobWithFile` after saving a `PENDING` job | Runs on the instance that accepted the HTTP request. See the claim and dispatch issues below |
| `StudyAdviceEventListener#onGradedAnswers` (`@Async`, `AFTER_COMMIT`) | Graded answers event | Per request; runs once on the instance that handled the request. No shared state |
| `MistakeService#onGradedAnswers`, `StudySessionService#onGradedAnswers` (`@EventListener`) | Graded answers event | Synchronous in the request transaction. Not background work |
| `DocumentTextExtractor` private `ExecutorService` | Document upload | Used only to time-limit extraction inside the request. Not background work |

There is no scheduled email sending, token cleanup or payment reconciliation job.
Verification emails are sent synchronously by `AuthService`.

### Generation job claim (PENDING → RUNNING)

- `processJobAsync` loads the job and unconditionally sets `RUNNING` and
  `startedAt`. It does not check that the job is still `PENDING`, so if it were
  invoked twice for the same job (a retry, a future poller, a second instance)
  both would generate questions and the chapter would get duplicates.
- **Fix:** an atomic conditional update,
  `UPDATE question_generation_jobs SET status = 'RUNNING', started_at = :now WHERE job_id = :id AND status = 'PENDING'`.
  The worker proceeds only if exactly one row changed. Statuses, timeouts and
  error messages are unchanged.

### Bug: job dispatched before its transaction commits

- **Where:** `QuestionGenerationJobService#startJob` and `#startJobWithFile`
  (`@Transactional`) call `asyncService.processJobAsync(jobId)` inside the
  transaction that inserts the job.
- **Scenario:** the executor thread can run before the insert commits. It then
  reads no row (`findById` → empty), logs "job not found" and returns. The job
  stays `PENDING` until the cleanup marks it `FAILED` 30 minutes later. More
  likely under load or with a slow commit.
- **Fix (small, applied):** dispatch after commit with
  `TransactionSynchronization#afterCommit` (falls back to immediate dispatch when
  no transaction is active).

### Restart survival (gap vs SRS §18, not fixed here)

- Orders: survive restarts. State is in the database and the next run on any
  instance expires them.
- Generation jobs: do **not** resume after a restart. The work queue is the
  in-memory executor; a job that was `PENDING` or `RUNNING` on an instance that
  stopped is never picked up again and is marked `FAILED` by the cleanup after
  30 minutes. The admin can start a new job. Resuming would need a database
  poller that claims `PENDING` jobs (the atomic claim added here is the
  building block). Out of scope for this change; listed as follow-up.

## Per-instance (in-memory) state

These are not shared between instances. Listed only; not changed here.

| State | Where | Effect with N instances |
|-------|-------|-------------------------|
| AI request pacing (`lastRequestTimeMs`, `app.ai.min-interval-ms`) | `ai/provider/OpenAiCompatibleProvider#enforcePacingThrottle` | Each instance paces itself; combined rate to the provider is up to N× the configured rate |
| Auth rate limits (login, register, forgot-password) | `auth/AuthRateLimiter` (`ConcurrentHashMap` of timestamps) | Limits are per instance; a client spread across N instances gets up to N× the allowance. Reset on restart |
| Contact form rate limit | `communication/service/ContactRateLimiter` | Same as auth: per instance, reset on restart |
| Cart per-user lock | `commerce/service/CartServiceImpl` (`ConcurrentHashMap<Long, Object>` + `synchronized`) | Serialises one user's cart changes on one instance only; concurrent requests on two instances are not serialised |
| Mock provider fail mode | `ai/provider/MockAiProvider` (`volatile failMode`) | Test/dev only |

Shared (database-backed) but not atomic:

| State | Where | Effect |
|-------|-------|--------|
| AI global daily cap | `ai/service/AiService` (`countCallsToday()` over `ai_usage_log`) | Shared across instances, but check-then-call; concurrent calls on any number of instances can slightly exceed the cap |
| AI per-user/per-admin limits | `ai/service/AiRateLimitService` (`ai_usage_log`) | Shared, same check-then-call overshoot |

Recommended follow-up for scaling beyond one instance: move the rate limiters
and the AI pacing to a shared store (for example a PostgreSQL table with an
atomic upsert, which needs no new infrastructure), and enforce the daily cap
with an atomic counter row.
