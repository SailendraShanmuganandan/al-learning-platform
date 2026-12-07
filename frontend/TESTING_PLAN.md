# Frontend Testing Plan

This plan covers the React 19 + Vite 8 + TypeScript 6 frontend. It is based on reading the code in `src/`, the backend DTOs in `backend/src/main/java`, and `docs/api-learning.md`, `docs/phase5-admin-frontend-notes.md` and `docs/phase6-student-frontend-notes.md`. Where a doc and the code disagree, the code and backend DTOs win.

## 1. Architecture facts that shape the tests

| Fact | Consequence for tests |
|------|-----------------------|
| `App.tsx` owns its `BrowserRouter`, `AuthProvider` and `CartProvider`. | Routing and guard tests render the real `<App />` after `window.history.pushState(path)`. Page tests use `renderWithProviders` with a `MemoryRouter`. |
| No data library (no React Query, no Redux). State lives in `AuthContext`, `CartContext` and component `useState`/`useEffect`. | The only providers are Router, Auth and Cart. |
| Every API module builds URLs as `` `${import.meta.env.VITE_API_BASE_URL}${path}` `` when it loads. Production builds pass `""` (same-origin, nginx proxies `/api`). | Tests pin `VITE_API_BASE_URL=""` so they behave like production. A gitignored `.env.local` would otherwise make local and CI runs differ. MSW handlers match `/api/...` against the jsdom origin. |
| The JWT is stored in `sessionStorage['al_session_token']`. `apiFetch` adds `Authorization: Bearer`. On load, `AuthProvider` checks a stored token with `GET /api/auth/me`. | Auth state is seeded by writing the token and answering `/api/auth/me` through MSW, so the real context code runs. |
| Cart and order responses are **snake_case on the wire** (`@JsonProperty` in `CartResponse`, `CartItemResponse`, `OrderResponse`). `normalizeCartResponse` and `normalizeOrder` convert them. | Mock factories send the real wire shape, so the normalizers are covered too. |
| Errors use `{ timestamp, status, error, message, fields? }` from `GlobalExceptionHandler`. `EMAIL_NOT_VERIFIED` fires a `window` event, `al:email-not-verified`. | Error factories copy this shape. |
| There's no `src/components/ui`, so no shadcn output to exclude. | Coverage excludes `main.tsx`, type-only files and the dead file below. |

## 2. Route inventory (`src/App.tsx`)

Guards: **public**: no guard. **auth**: `ProtectedRoute` (any logged-in user, including admins). **admin**: `AdminRoute` (role must be `ADMIN`, otherwise an inline "Access Denied" page; logged-out users go to `/login`).

`SiteLayout` picks `StudentLayout` for a logged-in STUDENT and `PublicLayout` otherwise.

| Path | Page | Layout | Guard | Feature folder |
|------|------|--------|-------|----------------|
| `/login`, `/register`, `/verify-email`, `/forgot-password`, `/reset-password` | Login, Register, VerifyEmail, ForgotPassword, ResetPassword | AuthLayout | public | auth |
| `/` | HomePage | SiteLayout | public | home |
| `/about` | AboutPage | SiteLayout | public | about |
| `/subjects`, `/subjects/:id`, `/chapters/:id` | Subjects, SubjectDetail, ChapterDetail (embeds `ChapterQuizCard`) | SiteLayout | public | academic |
| `/products`, `/products/:slug` | Products, ProductDetail | SiteLayout | public | catalog |
| `/classes`, `/classes/:id` | Classes, ClassDetail | SiteLayout | public | classes |
| `/announcements`, `/announcements/:id`, `/contact` | Announcements, AnnouncementDetail, Contact | SiteLayout | public | communication |
| `/privacy`, `/terms`, `/returns`, `/delivery` | 4 policy pages | SiteLayout | public | policies |
| `/quizzes/:quizId` | StudentChapterQuizStartPage | SiteLayout | public (sends guests to login) | learning-student |
| `/dashboard` | DashboardPage | StudentLayout | auth | dashboard |
| `/profile`, `/addresses` | Profile, Addresses | StudentLayout | auth | profile, addresses |
| `/cart`, `/checkout` | Cart, Checkout | StudentLayout | auth | cart, orders |
| `/orders`, `/orders/:orderId`, `/orders/:orderId/confirmation` | Orders, OrderDetail, OrderConfirmation | StudentLayout | auth | orders |
| `/my/classes` | MyClasses | StudentLayout | auth | classes |
| `/my-videos`, `/my-videos/:productId` | MyVideos, MyVideoPlayer | StudentLayout | auth | videos |
| `/learning-overview` (+ legacy `/learning`) | StudentLearningOverview | StudentLayout | auth | learning-student |
| `/syllabus-progress` (+ `/learning/progress`) | StudentProgress | StudentLayout | auth | learning-student |
| `/my-mistakes` (+ `/learning/mistakes`) | StudentMistakes | StudentLayout | auth | learning-student |
| `/study-session` (+ `/learning/study`), `/learning/study/:sessionId` | StudySessionStart, StudySessionDetail | StudentLayout | auth | learning-student |
| `/overall-quiz` (+ `/learning/assessments/overall`), `/diagnostic` (+ `/learning/assessments/diagnostic`), `/assessments/:assessmentId`, `/learning/assessments` | OverallQuiz, Diagnostic, Assessment, AssessmentsHistory | StudentLayout | auth | learning-student |
| `/attempts/:attemptId`, `/my-quizzes`, `/quizzes/:quizId/my-attempts` | QuizAttempt, MyAttempts | StudentLayout | auth | learning-student |
| `/admin` | AdminDashboard | AdminLayout | admin | admin/dashboard |
| `/admin/subjects`, `/admin/subjects/:subjectId/chapters`, `/admin/chapter-topics`, `/admin/chapter-documents` | Subjects, Chapters, ChapterTopics, ChapterDocuments | AdminLayout | admin | admin/* |
| `/admin/products`, `/admin/orders`, `/admin/orders/:id`, `/admin/payments` | Products, Orders, OrderDetail, Payments | AdminLayout | admin | admin/* |
| `/admin/classes`, `/admin/class-registrations` | Classes, ClassRegistrations | AdminLayout | admin | admin/classes |
| `/admin/announcements`, `/admin/contact-messages` | Announcements, ContactMessages | AdminLayout | admin | admin/communication |
| `/admin/users`, `/admin/ai-usage`, `/admin/ai-generation` | Users, AiUsage, AiGeneration | AdminLayout | admin | admin/* |
| `/admin/quizzes`, `/admin/question-bank`, `/admin/question-bank/new`, `/admin/question-bank/:id`, `/admin/question-review`, `/admin/question-reports` | Quizzes, QuestionBank, QuestionForm, QuestionReview, QuestionReports | AdminLayout | admin | learning-admin |
| `/admin/analytics` = `/admin/learning-analytics`, `/admin/learning-analytics/chapters/:chapterId`, `/admin/learning-analytics/students/:userId` | LearningOverview, ChapterAnalytics, StudentLearning | AdminLayout | admin | learning-admin |
| `*` | NotFoundPage | none | public | components/layout |

## 3. API modules and endpoints

| Module | Endpoints |
|--------|-----------|
| `api/authApi.ts` (also exports `apiFetch`) | `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/auth/me`, `GET /api/auth/verify-email?token=`, `POST /api/auth/resend-verification`, `POST /api/auth/forgot-password`, `POST /api/auth/reset-password` |
| `api/cartApi.ts` | `GET /api/cart`, `POST /api/cart/items`, `PATCH /api/cart/items/{id}`, `DELETE /api/cart/items/{id}`, `DELETE /api/cart/items` |
| `api/orderApi.ts` | `POST /api/orders`, `GET /api/orders`, `GET /api/orders/{id}`, `POST /api/payments/create` |
| `api/userApi.ts` | `GET/PATCH /api/users/me`, `GET/POST /api/addresses`, `GET/PATCH/DELETE /api/addresses/{id}` (PATCH is also used for set-default) |
| `api/productApi.ts` | `GET /api/products`, `GET /api/products/{slug}`, `GET /api/chapters/{id}/products`, admin `/api/admin/products[/{id}][/status][/attachment-pdf][/playback]` |
| `api/videoApi.ts` | `GET /api/my/videos`, `GET /api/my/videos/{productId}`, `GET /api/my/videos/{productId}/notes-pdf`, `GET /api/admin/products/{id}/playback` |
| `api/subjectApi.ts` | `GET /api/subjects`, `GET /api/subjects/{id}`, admin `/api/admin/subjects[/{id}][/status]` |
| `api/chapterApi.ts` | `GET /api/subjects/{id}/chapters`, `GET /api/chapters/{id}`, admin `/api/admin/subjects/{id}/chapters`, `/api/admin/chapters[/{id}][/status]` |
| `api/classApi.ts` | `GET /api/classes`, `GET /api/classes/{id}`, `POST /api/classes/{id}/register`, `/api/my/class-registrations[/{id}][/cancel]`, admin `/api/admin/classes…`, `/api/admin/class-registrations…` (+ `pending-count`) |
| `api/communicationApi.ts` | `GET /api/announcements[/{id}]`, `POST /api/contact`, admin `/api/admin/announcements…`, `/api/admin/contact-messages…` (+ `unread-count`) |
| `api/adminCommerceApi.ts` | `/api/admin/orders[/{id}][/fulfillment-status]`, `/api/admin/payments[/{id}/refund][/{id}/resolve-review][/needs-review-count]` |
| `api/adminDashboardApi.ts` | `/api/admin/dashboard/summary`, `/revenue`, `/top-products` |
| `api/adminUserApi.ts` | `/api/admin/users[/{id}][/role][/status]` |
| `api/adminAiApi.ts` | `GET /api/ai/status`, `GET /api/admin/ai-usage` |
| `api/adminAiGenerationApi.ts` | `/api/admin/chapters/{id}/question-generation-jobs`, `/api/admin/question-generation-jobs[/{id}]` |
| `api/adminChapterDocumentApi.ts` | `/api/admin/chapters/{id}/documents`, `/api/admin/documents/{id}` |
| `features/learning-student/api.ts` | quizzes (`/api/quizzes/{id}`, `/attempts`, `/my-attempts`), `/api/chapters/{id}/quiz`, `/api/quiz-attempts/{id}[/submit]`, `/api/me/mistakes[/summary][/practice]`, `/api/me/progress`, `/api/me/recommendations/next`, `/api/me/learning/overview`, `/api/me/study-sessions…` (create/get/list/item complete/abandon), `/api/diagnostic-assessments…`, `/api/me/diagnostic-assessments[/onboarding-status]`, `/api/assessments/available-chapters`, `/api/questions/{id}/reports`, `/api/questions/{id}/mistake-explanation`, `/api/me/study-advice`, `GET /api/ai/status` |
| `features/learning-admin/api.ts` | `/api/admin/quizzes…`, `/api/admin/questions…` (list/detail/create via `/api/admin/chapters/{id}/questions`, `PUT` update, status, approve/archive/restore, bulk-status/approve/archive/explanations), `/api/admin/chapters/{id}/topics`, `/api/admin/topics/{id}`, `/api/admin/question-reports…`, `/api/admin/learning-analytics/{overview,chapters/{id},students/{id}}` |

Doc note: `phase5-admin-frontend-notes.md` §3.4 already shows the correct bulk-status response, `{ updatedIds, skipped: [{ id, reason }] }`. It matches `BulkStatusResponse.java`.

## 4. Business-critical logic to unit test

- **Auth and token**: `AuthContext` login/logout/restore, `apiFetch` adding the Bearer header and normalizing errors (including bodies that aren't JSON), the `EMAIL_NOT_VERIFIED` event, and the role-based post-login redirect in `LoginPage`.
- **Route guards**: `ProtectedRoute` (logged-out user goes to `/login` with `from`), `AdminRoute` (student sees Access Denied, admin gets in), `SiteLayout` choosing the shell by role, and the unverified-email banner and resend in `StudentLayout`.
- **Zod schemas**: register (password rules, E.164 phone, `acceptTerms` must be `true`), login, contact (E.164, honeypot `website`), and the admin question form (2–6 options, exactly one correct, no duplicate text ignoring case, topic required only for `APPROVED`).
- **Cart and checkout**: the normalizers, line totals and subtotal, the delivery fee (physical items mean a fee; digital-only means 0 and "Digital-Only Order"), the address requirement, and checkout error codes (`VIDEO_ALREADY_OWNED`, `VIDEO_PENDING_ORDER`, `PRICE_CHANGED`…).
- **Orders and payment**: badges for payment status (`PENDING` "Awaiting payment", `PAID`, failed, `EXPIRED`), the expiry countdown, the `?payment=return` polling (confirmed, or "Payment status pending" after 15×2s), `?payment=cancelled`, courier and tracking shown when present, and the video access banner on paid orders.
- **Quizzes**: `QuestionRunner` (answer, navigate, review, submit, drafts in `localStorage`, `UNANSWERED_QUESTIONS` error), `ResultView` (correct/incorrect counts, "Incorrect only" filter, explanations expanded by default only for incorrect answers, "Show explanation" toggle, report question, AI "Explain my mistake" hidden unless `studentFeaturesEnabled`).
- **Study sessions**: countdown, live announcements, "Time's up", completing items, abandoning.
- **Progress**: `LevelBadge` (`INSUFFICIENT_DATA`/`NOT_ENOUGH_DATA`/unknown values show the neutral "Not enough data yet", never styled like WEAK), `recommendationToRoute`, `mapStudentError`.
- **Admin**: question bank filters and Spring pagination (`content`, `totalElements`, `totalPages`, `number`, `size`), the exact create/update payload (`optionText`, `optionOrder` starting at 1, `isCorrect`, plus `saveMode` on create), the answered-question lock, `BulkResultDialog`, fulfilment steps (the `SHIPPED` step sends courier and tracking).

## 5. Risk-ranked test order

| # | Area | Why it ranks here |
|---|------|-------------------|
| 1 | Auth, guards, `apiFetch` | Every page depends on them, and they're security-relevant: role leaks, token handling. |
| 2 | Checkout totals, payment return and order status | Money. A mismatch between what's shown and what's charged causes disputes. |
| 3 | Quiz runner, results, explanations, AI gate | Main student value. Showing answers early or showing AI while it's disabled would break product rules. |
| 4 | Admin question form and bulk status | Bad data here reaches every student. Option-lock rules come from the backend. |
| 5 | Admin commerce (fulfilment) | Shipping data that students rely on. |
| 6 | Public pages, policies, contact | Low logic but legally required links. The 429 message is user-facing. |
| 7 | Shared utilities and formatters | Mostly covered indirectly through 1–6. |

## 6. Hard-to-test code

| Code | Problem | Approach |
|------|---------|----------|
| API modules read `VITE_API_BASE_URL` when imported. | Changing the base URL needs a module reload. | Pin `""` in the Vitest config. For base-URL unit tests, use `vi.stubEnv` + `vi.resetModules` + dynamic import. |
| Direct `fetch` in `chapterApi`, `classApi`, `productApi`, `subjectApi`, `videoApi` (bypassing `apiFetch`). | Error handling differs from module to module. | MSW intercepts `fetch` at the network level, so no refactor is needed. |
| `OrderDetailPage` / `OrderConfirmationPage` use `setInterval` + `Date.now()` for polling and countdown, and **`form.submit()`** to send the user to PayHere. | Timers, and jsdom doesn't implement `form.submit`. | Fake timers with `shouldAdvanceTime`. Stub `HTMLFormElement.prototype.submit` and assert the form's action and hidden fields. |
| `StudentStudySessionDetailPage` countdown. | Timer. | Fake timers. |
| `QuestionRunner` persists drafts to `localStorage` and adds a `beforeunload` listener. | State shared between tests. | `localStorage.clear()` in the global setup. |
| `alert()` in several pages. | jsdom doesn't implement it. | Stubbed in setup. |
| Huge page components (`AdminProductsPage` 1470 lines, `AdminQuestionReviewPage` 1326, `AdminDashboardPage` 1027, `AdminQuestionFormPage` 1014). | Logic is tangled with markup. | Test through the UI. The form schema is tested through the form, not by exporting it. |
| Charts (recharts) on the admin dashboard and analytics pages. | jsdom has no layout (`ResizeObserver`, zero sizes). | `ResizeObserver` stub. Assert on data text, not chart internals. |
| `features/learning-student/components/StudentLayout.tsx`. | **Dead code**: nothing imports it (the app uses `components/layout/StudentLayout.tsx`). | Excluded from coverage. Worth deleting. |

## 7. Findings from the analysis (bugs). Tests are marked `it.fails`.

1. **Checkout shows the wrong delivery fee.** `features/orders/CheckoutPage.tsx:74` hardcodes `150`. The backend charges `app.delivery.flat-fee` (default **350.00**) and also has a free-delivery threshold (`OrderServiceImpl`). The total shown before payment differs from the order total. Expected: use a fee from the backend (a cart/checkout quote) or at least the same value, and say it's an estimate.
2. **Editing an existing question loads blank options.** `features/learning-admin/pages/AdminQuestionFormPage.tsx:194` and `:387` read `o.text`, but the backend `QuestionOptionResponse` sends `optionText`. In edit mode every option input is empty, so saving fails validation or forces retyping. The "Archive and create replacement" prefill is also blank. Expected: `o.optionText ?? o.text`.
3. **Invalid attempt id shows a spinner forever.** `features/learning-student/pages/StudentQuizAttemptPage.tsx`: when `attemptId` isn't a number, the effect returns early and `loading` stays `true`. Expected: an error state such as "attempt not found".

Found while writing tests (each also has an `it.fails` test):

4. **Doubled API base URL.** All 12 calls in `api/communicationApi.ts` pass `` `${API_BASE_URL}/api/...` `` into `apiFetch`, which adds the base URL again. Production (empty base) works. Local dev with `VITE_API_BASE_URL=http://localhost:8080` breaks announcements, the contact form and admin contact messages. Expected: pass the bare `/api/...` path. Test: `api/authApi.test.ts`.
5. **Pending-order link never shows.** `features/orders/CheckoutPage.tsx` reads checkout error details from `err.data`, but `GlobalExceptionHandler` puts them at the top level (`body.putAll(details)`). The "View Pending Order #N" link for `VIDEO_PENDING_ORDER` never renders. Test: `CheckoutPage.test.tsx`.
6. **Resource recommendations link to a broken URL.** `features/learning-student/recommendationHelper.ts` expects `target.kind === 'VIDEO'` and `target.slug`. The backend sends `kind: "PRODUCT"`, `productSlug`, `productType` and `owned`, so resource recommendations link to `/products/<numeric id>`, which the slug route can't resolve. Expected: `/my-videos/{productId}` for an owned video, otherwise `/products/{productSlug}`. Test: `recommendationHelper.test.ts`.
7. **Diagnostic page crashes.** `GET /api/assessments/available-chapters` returns `List<SubjectAvailableChaptersDto>` (`[{ subjectId, subjectName, chapters: [{ chapterId, name, chapterOrder, eligibleCount }] }]`). `StudentDiagnosticPage` reads `res.chapters` and then throws while rendering (`availableChapters.reduce` on `undefined`), so the diagnostic assessment can't be started at all. Test: `StudentAssessmentStart.test.tsx`.
8. **Reporter column always blank.** `AdminQuestionReportsPage` renders `rep.reporterName`, but the backend sends `reporter: { userId, fullName }`. Test: `AdminQuestionReportsPage.test.tsx`.
9. **Admin analytics KPI always 0.** `AdminLearningOverviewPage` reads `totalStudentsWithData`, but the backend sends `totalStudentsWithAnyData`, so "Students with Evaluated Data" always shows 0. Test: `AdminLearningOverviewPage.test.tsx`.
10. **Product filters silently dropped.** In `features/catalog/ProductsPage.tsx` the search debounce calls `updateParams` with the `searchParams` from an earlier render, 400 ms later. A filter changed in that window (right after the page loads, or right after typing a search) is silently reverted. Test: `ProductsPage.test.tsx`.

Observations (not bugs; no failing tests):

- **Accessibility:** these controls have no accessible name, so tests find them by placeholder, title or neighbouring text:
  - the checkout address cards (`role="radiogroup"` around clickable `div`s);
  - the question-bank pager buttons (icon only);
  - the question-bank row checkboxes;
  - the question-form topic, difficulty and language selects (labels without `htmlFor`).
- **Native email check:** `ContactPage` has no `noValidate`, so the browser's own `type="email"` check runs first and the zod "valid email" message never appears.
- **Edit mode needs a topic:** in the admin question form, "Save Changes" always takes the approve path, so it requires a topic even when editing a PENDING question.
- **Admins can open student pages:** `ProtectedRoute` lets admins into student-only pages such as `/cart` and `/checkout`.
- **No shared formatting:** currency is formatted in 12 separate places in two styles (`Rs. 1,200.00` and the `Intl` LKR format). No date is formatted with `Asia/Colombo`; dates show in the viewer's timezone.
- **Old Node version:** Node 20 (CI and the frontend Dockerfile) reached end of life in April 2026.

## 8. Tooling decision

Vitest **4.1** + jsdom **29** + `@testing-library/jest-dom` **6.10** + MSW **2.15** + `@testing-library/react` 16 / `user-event` 14.

Newer majors (Vitest 5, MSW 3, jest-dom 8, jsdom 30+) need Node ≥ 22.12 or 22.22. CI and the frontend Dockerfile use Node 20, and the local machine has 22.18. The chosen versions support Vite 8, React 19 and TypeScript 6 and run on both. **Follow-up:** Node 20 reached end of life in April 2026. Moving CI and the Dockerfile to Node 22 or 24 would allow the newer majors.
