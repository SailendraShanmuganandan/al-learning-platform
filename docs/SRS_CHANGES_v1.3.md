# SRS Changes & Post-AI Phase Decisions (v1.3)

This document formalizes the decisions made after the initial AI development phase and outlines their implementation across the platform.

---

## Part A: Explanations & Student AI Decoupling

### 1. Student AI Features Decoupled & Switched Off
- **Feature Flag**: Added `app.ai.student-features-enabled` (env: `AI_STUDENT_FEATURES_ENABLED`, default `false`).
- **Endpoint Behavior**:
  - `POST /api/questions/{questionId}/mistake-explanation`: returns `404 Not Found` when disabled.
  - `GET /api/me/learning/advice`: returns `{ "advice": null }` when disabled.
  - `StudyAdviceEventListener`: ignores attempt completion events without invoking AI when disabled.
- **Frontend Decoupling**:
  - `GET /api/ai/status` exposes `studentFeaturesEnabled`.
  - Student views (`ResultView`, `StudentMistakesPage`, `StudentLearningOverviewPage`) omit AI call buttons and advice cards when disabled.
  - Rule-based study recommendations and mistake categorization remain fully functional.

### 2. Grounded Explanations Generated at Creation Time
- Explanations are pre-computed during question generation or admin review. Students read stored explanations directly with zero runtime LLM calls.
- **Generation Prompt Update**: Updated `QUESTION_GENERATION` to strictly instruct grounding: explains why the correct option is right and other options are wrong based exclusively on the provided excerpt text.
- **Validation**: Reject questions without explanations or with explanations exceeding character limit.
- **Admin Review Features**:
  - `POST /api/admin/questions/{id}/generate-explanation`: Single explanation suggestion using `AiFeature.EXPLANATION_GENERATION`.
  - `POST /api/admin/questions/bulk-generate-explanations`: Bulk suggestion for up to 50 questions missing explanations.
  - Added `missingExplanation=true` filter to question search.

---

## Part B: AI Safety Valves & Cost Controls

### 1. Global AI Kill Switch
- `app.ai.enabled` (env: `AI_ENABLED`, default `true`).
- When `false`, all AI calls fail immediately with HTTP 409 (`AI_DISABLED`).
- Background generation jobs reject new requests and terminate active execution gracefully.

### 2. Daily Global Call Cap
- `app.ai.global-daily-call-cap` (env: `AI_GLOBAL_DAILY_CALL_CAP`, default `200`).
- Configurable timezone `app.ai.daily-cap-timezone` (default `Asia/Colombo`).
- When cap is reached, `AiService` blocks calls with `AI_DAILY_CAP_REACHED` before provider execution, preventing usage runaway.
- `GET /api/admin/ai/usage` reports `callsToday`, `dailyCap`, and `dailyCapTimezone`.

### 3. Pacing Throttle & Resilient Backoff
- `app.ai.min-interval-ms` (default `1000ms`): enforces minimum delay between consecutive calls in `OpenAiCompatibleProvider`.
- Automatic exponential backoff retries for transient errors (HTTP 429 rate limits, 5xx server errors, timeouts).
- Fast fail on 400, 401, 403 errors.

---

## Part C: Policy Pages & Terms Acceptance

### 1. Public Policy Pages
- Implemented responsive, compliant policy pages at:
  - `/privacy`: Privacy Policy
  - `/terms`: Terms of Service
  - `/returns`: Returns & Refunds Policy (7-day window for physical goods)
  - `/delivery`: Delivery Policy (PromptX / standard couriers, 2–4 business days)
- Site configuration managed in `frontend/src/config/siteConfig.ts`.
- Accessible via footers in both `PublicLayout` and `StudentLayout`, plus checkout consent note.

### 2. Audit Trail for Terms Acceptance (Migration V22)
- Added `terms_accepted_at` (TIMESTAMPTZ) and `terms_version` (VARCHAR(32)) to `users` table.
- Student registration form requires explicit checkbox acceptance of Terms & Privacy Policy (`acceptTerms = true`).
- Timestamp and version (e.g. `"1.0"`) recorded on user account creation.

---

## Part D: Order Delivery & Courier Tracking

### 1. Flat Delivery Fee & Free Shipping Threshold
- Configured in `application.properties`:
  - `app.delivery.flat-fee=${DELIVERY_FLAT_FEE:350.00}`: Flat fee of 350 LKR for physical goods (notes/books).
  - `app.delivery.free-threshold=${DELIVERY_FREE_THRESHOLD:0.00}`: Optional threshold above which physical shipping is free.
- Pure digital orders (video courses/classes) have strictly `0.00 LKR` delivery fee.

### 2. Structured Courier Tracking (Migration V23)
- Added `courier_name` (VARCHAR(100)) and `tracking_number` (VARCHAR(100)) to `orders` table.
- **Admin Dispatch**:
  - `PATCH /api/admin/orders/{id}/fulfillment-status` accepts `courierName`, `trackingNumber`, and `trackingNote` when transitioning to `SHIPPED`.
- **Student Visibility**:
  - Student order detail view displays courier partner, tracking number, and dispatch note under delivery progress.
