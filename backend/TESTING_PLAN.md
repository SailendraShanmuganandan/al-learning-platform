# Backend Learning-Engine Test Plan

Closes the coverage gaps listed in `docs/phase5-6-final-report.md` (verification table, rows 1–16).

## Test infrastructure (reused, not replaced)

- **Database:** existing integration tests use **H2 in PostgreSQL mode** with `ddl-auto=create-drop` and Flyway disabled. One H2 database per Spring context. New integration tests keep this approach.
- **Shared support class:** `learning/support/LearningIntegrationTestSupport` is the base for the new HTTP tests. It provides one shared Spring context (one property set), a MockMvc with the real security filter chain, JWT tokens from `JwtService`, a full clean-up before each test, and fixture builders (users, subject/chapter/quiz/topic, approved questions, completed attempts and assessments, study sessions).
- **Flyway V1–V23 on PostgreSQL:** these migrations use PostgreSQL SQL and can't run on H2. `FlywayMigrationsPostgresTest` runs every migration against a real `postgres:16-alpine` (Testcontainers 2.x, managed by the Spring Boot BOM). It then checks that Hibernate `ddl-auto=validate` accepts the schema. The test is skipped automatically when Docker is unavailable.
- **Time:** production code calls `OffsetDateTime.now()` directly; there's no injectable `Clock`. Tests never sleep. They control time through the data: they store sessions, jobs and AI usage rows with start times in the past or future, then call the scheduled method directly.
- **No external calls:** AI uses the `mock` provider. Provider retry and back-off tests use a local JDK `com.sun.net.httpserver.HttpServer` stub, which plays the role of MockWebServer without adding a dependency.

## Targets

| # | Area | Class(es) under test | Type | New test class |
|---|------|----------------------|------|----------------|
| 1 | Syllabus progress | `ProgressController` → `AnalyticsService#getProgress`, `PerformanceCalculator` | MockMvc integration + unit | `ProgressIntegrationTest`, `PerformanceCalculatorConfigTest` |
| 2 | Recommendations and overview | `RuleBasedRecommendationStrategy` (pure), `RecommendationService`, `RecommendationController` | Unit (strategy) + MockMvc | `RuleBasedRecommendationStrategyTest`, `RecommendationIntegrationTest` |
| 3 | Study sessions | `StudySessionController` (5 routes), `StudySessionService` (`assertOpen`, `onGradedAnswers`, `cleanupExpiredSessions`) | MockMvc integration | `StudySessionIntegrationTest` |
| 4 | Question reports | `QuestionReportController`, `QuestionReportService`, `AdminQuestionReportController`; effective low-correct-rate config | MockMvc integration | `QuestionReportIntegrationTest` |
| 5 | Admin learning analytics | `AdminLearningAnalyticsController`, `AdminLearningAnalyticsService` | MockMvc integration | `AdminLearningAnalyticsIntegrationTest` |
| 6 | Dashboard learning fields | `DashboardServiceImpl`, `LearningAdminStatsServiceImpl` | Integration + Mockito unit (fallback) | `DashboardLearningFieldsTest` |
| 7 | Admin question list and pending counts | `AdminQuestionController#getAllQuestions`, `QuizService` | MockMvc integration | `AdminQuestionListIntegrationTest` |
| 8 | Insufficient questions → 409 | `QuizController`, `AssessmentController` | MockMvc integration | `InsufficientQuestionsIntegrationTest` |
| 9 | Answer-leak security | attempt, assessment, study-session and mistake-practice responses | MockMvc (raw JSON) | `AnswerLeakSecurityIntegrationTest` |
| 10 | Verified-email guard | `AssessmentService` → `EmailVerificationGuard` vs other flows | MockMvc integration | `VerifiedEmailGuardIntegrationTest` |
| 11 | Mistake mastery, all 5 sources | `MistakeService#onGradedAnswers`, publishers in `QuizAttemptService` / `AssessmentService`, analytics | Integration | `MistakeSourcesIntegrationTest` |
| 12 | Student AI disabled/enabled | `MistakeExplanationController`, `StudentAiAdviceController`, `StudyAdviceEventListener`, `/api/ai/status` | MockMvc integration, two contexts | `StudentAiToggleIntegrationTest` |
| 13 | AI safety valves | `AiService`, `AiRateLimitService`, `OpenAiCompatibleProvider` | Integration + local HTTP stub | `AiSafetyValvesCoverageTest` |
| 14 | Question generation job lifecycle | `QuestionGenerationJobService`, `QuestionGenerationAsyncService`, `StuckJobCleanupScheduler` | Integration (mock provider) | `QuestionGenerationLifecycleTest` |
| 15 | Admin question payload contract + bulk-status shape | `AdminQuestionController` | MockMvc contract | `AdminQuestionContractTest` |
| — | Migrations on PostgreSQL | Flyway V1–V23 | Testcontainers | `FlywayMigrationsPostgresTest` |

## Findings from reading the code (before writing tests)

- **`PerformanceCalculator` ignores the configured thresholds.** WEAK and STRONG are hardcoded at 50%/80% instead of using `weak-threshold`/`strong-threshold`. The trend logic hardcodes a 10-vs-10 split and a delta of 10, ignoring `trend-delta-points`/`trend-min-answers`. With `accuracy-window < 20` it throws (`subList(10, 20)`). Defaults behave correctly. Tests: `@Disabled` correct-behaviour tests.
- **Kill switch status code.** `docs/SRS_CHANGES_v1.3.md` says AI calls fail with **409** `AI_DISABLED` when `AI_ENABLED=false`. `AiUnavailableException` maps to **503** (the existing `AiSafetyHttpIntegrationTest` asserts 503). Test: `@Disabled` 409 test per the SRS.
- **Study-session "expiry" is `ABANDONED`.** `StudySessionStatus` has no `EXPIRED`; docs list `ACTIVE`/`COMPLETED`/`ABANDONED`. Overdue sessions become `ABANDONED` (the scheduled method is `cleanupExpiredSessions`). Tests assert the documented contract.
- **Effective low-correct-rate config.** `application.properties` (10 answers / 40%) and `application.yml` (20 / 20%) both set it. `.properties` wins at the same location, so a test asserts the effective 10 / 40.
- **Admin question create endpoint** is `POST /api/admin/chapters/{chapterId}/questions`. The backend enforces ≥2 non-blank options and exactly one correct option only when approving. "At most 6" and "no duplicates" exist only in the frontend form and the AI-generation validator, with no backend rule documented for manual questions.
