# AI Integration Foundation Architecture & Guide

This document describes the design, configuration, security controls, and usage guidelines for the **A/L Learning Platform AI Integration Layer** (SRS section 3.25, FR-AI-01 to FR-AI-07, SEC-16, SEC-17, SEC-19, SEC-20, and NFR-16).

---

## 1. Architectural Overview

The AI layer is structured around provider independence, defense-in-depth security, and non-blocking failure tolerance:

```
[ Domain Service (e.g. MistakeExplanationService) ]
                    |
                    v
            [ AiAccessGuard ]
        (Active account & email verified)
                    |
                    v
          [ AiRateLimitService ]
    (Rolling 24h limits & min intervals)
                    |
                    v
              [ AiService ]
   +---------------------------------------+
   |  1. PII Redaction Filter (FR-AI-05)   |
   |  2. Injection Barrier (SEC-17)        |
   |  3. Call Provider (Mock / OpenAI)     |
   |  4. Token Audit Log (SEC-19/20)       |
   |  5. Structured Output / Retry         |
   +---------------------------------------+
                    |
                    v
           [ AiProvider SPI ]
           /                \
          v                  v
  [ MockAiProvider ]   [ OpenAiCompatibleProvider ]
  (Default, offline,   (OpenAI, Groq, DeepSeek,
   zero-cost canned)    Mistral, Ollama, etc.)
```

### Key Principles
1. **Single Entry Point**: All application features consume AI strictly through `AiService`. Domain services never interact directly with HTTP clients or providers.
2. **Decoupled Availability (FR-AI-06)**: Core assessment, learning, and commerce features operate normally if the AI provider fails, times out, or is in failure mode.
3. **No Prompts/Responses in Database (SEC-19 / SEC-20)**: `ai_usage_log` stores only metadata (user ID, feature, tokens, timestamp). Prompts and generated text are never stored.
4. **Never Log Secrets or Payloads (SEC-16)**: API keys, request bodies, and response bodies are strictly excluded from logs.

---

## 2. Environment Variables & Configuration

Configure these variables in your `.env` file (see `.env.example`):

| Variable | Default | Purpose / Allowed Values |
| :--- | :---: | :--- |
| `AI_PROVIDER` | `mock` | `mock` (free, offline, deterministic) or `openai-compatible` (external LLM API). |
| `AI_BASE_URL` | *(empty)* | Base URL for OpenAI-compatible endpoints (e.g. `https://api.openai.com/v1`, `http://localhost:11434/v1`). |
| `AI_API_KEY` | *(empty)* | API authorization bearer token. In staging, startup will fail if missing when provider is not `mock`. |
| `AI_MODEL` | `gpt-3.5-turbo` | Model name to request (e.g. `gpt-4o-mini`, `llama-3.1-70b`, `mistral-small`). |
| `AI_TIMEOUT_SECONDS` | `30` | Connect/read timeout for HTTP calls. |
| `AI_MAX_OUTPUT_TOKENS`| `2048` | Maximum completion tokens allowed. |
| `AI_MOCK_FAIL` | `false` | When `true`, forces mock provider to fail/time out for resilience testing and regression validation. |
| `AI_LIMIT_CHATBOT_PER_DAY` | `20` | Max chatbot queries per student per rolling 24 hours. |
| `AI_LIMIT_MISTAKE_EXPLANATION_PER_DAY` | `20` | Max uncached mistake explanations per student per rolling 24 hours. |
| `AI_LIMIT_STUDY_ADVICE_MIN_INTERVAL_MINUTES` | `60` | Minimum minutes between personalized study advice generations per student. |

---

## 3. How Future Features Call `AiService`

### A. Simple Text Completion
```java
@Service
public class ChatbotService {

    private final AiService aiService;
    private final AiAccessGuard accessGuard;
    private final AiRateLimitService rateLimitService;

    public String askAssistant(Long studentUserId, String studentQuestion) {
        // 1. Verify user eligibility (ACTIVE + verified email)
        accessGuard.checkAccess(studentUserId);

        // 2. Check rolling rate limit
        rateLimitService.checkRateLimit(studentUserId, AiFeature.CHATBOT);

        // 3. Invoke AiService
        String systemPrompt = "You are a friendly G.C.E. A/L ICT tutor. Explain concepts clearly and concisely.";
        return aiService.call(
                AiFeature.CHATBOT,
                studentUserId,
                systemPrompt,
                studentQuestion,
                AiCallOptions.defaults()
        );
    }
}
```

### B. Structured JSON Output with Validation
```java
public record GeneratedQuestionDto(
        String questionText,
        List<String> options,
        String correctOption,
        String explanation
) {}

@Service
public class QuestionGenerationService {

    private final AiService aiService;

    public GeneratedQuestionDto generateQuestion(String chapterContent) {
        String systemPrompt = "Generate one multiple-choice question in JSON format.";

        return aiService.callForJson(
                AiFeature.QUESTION_GENERATION,
                null, // Admin/system background task
                systemPrompt,
                chapterContent,
                AiCallOptions.withMaxTokens(1024),
                GeneratedQuestionDto.class,
                question -> {
                    // Custom validation rule: must have at least 4 options
                    if (question.options() == null || question.options().size() < 4) {
                        throw new IllegalArgumentException("Question must have at least 4 options.");
                    }
                }
        );
    }
}
```

---

## 4. Mandatory Rules for All AI Features

Every developer implementing or extending an AI-powered feature must adhere to the following rules:

1. **Defense-in-Depth PII Protection (FR-AI-05)**:
   - While `AiPiiGuard` automatically redacts email addresses and phone numbers, callers must **never** send student full names, home addresses, or national IDs in the prompt context.
2. **Untrusted Data Delimitation (SEC-17)**:
   - System prompts and instructions must be kept strictly separate from user input.
   - User inputs are automatically wrapped inside `<UNTRUSTED_USER_DATA>` tags with prompt injection guardrails.
3. **Never Trust Raw Output**:
   - Always use `callForJson` with a schema validator for structured data.
   - All generated questions, flashcards, or content must enter a `PENDING` review state.
4. **Never Automate Official Scoring or Approval**:
   - AI must **never** grade student official submissions, award marks, or auto-publish quiz questions without human administrator review.
5. **Rate Limiting (FR-AI-01)**:
   - Always call `aiRateLimitService.checkRateLimit(userId, feature)` before dispatching user-facing AI generation.

---

## 5. Switching from Mock to a Real Provider

To switch from the default offline mock to a live provider (e.g. OpenAI, Groq, Ollama, DeepSeek):

1. Set `AI_PROVIDER=openai-compatible` in your `.env`.
2. Set `AI_BASE_URL` to your provider's chat completions endpoint:
   - **OpenAI**: `https://api.openai.com/v1`
   - **Groq**: `https://api.groq.com/openai/v1`
   - **DeepSeek**: `https://api.deepseek.com/v1`
   - **Local Ollama**: `http://localhost:11434/v1`
3. Set `AI_API_KEY` to your provider key.
4. Set `AI_MODEL` to your chosen model identifier (e.g. `gpt-4o-mini`, `llama-3.1-70b-versatile`, `deepseek-chat`).
5. Restart the backend service.
6. Check `GET /api/ai/status` — it should return:
   ```json
   {
     "available": true,
     "provider": "live"
   }
   ```

---

## 6. Student AI Features Implementation

### A. "Explain My Mistake" (FR-ANA-05, FR-ANA-06, FR-QBANK-12)

- **Endpoint**: `POST /api/questions/{questionId}/mistake-explanation` (Student only)
- **Request Body**: `{ "selectedOptionId": 123 }`
- **Security & Authorization**:
  - Requires authenticated `STUDENT` with `ACTIVE` status and verified email (`AiAccessGuard`).
  - Verifies that the student actually selected that option and answered that question incorrectly in a completed attempt (`quiz_answers` or `diagnostic_assessment_answers`). Otherwise returns `403 Forbidden`.
- **Caching (`ai_explanation_cache`)**:
  - Keys: `(question_id, selected_option_id)`.
  - On cache hit: returns cached explanation immediately with `cached=true` (fast, free, zero token cost, bypasses rate limiter).
  - On cache miss: validates rolling daily rate limit (default 20 requests / 24 hours), calls `AiService.callForJson`, sanitizes output (strips HTML/links, enforces max chars limit), saves to `ai_explanation_cache`, and returns `cached=false`.
- **Cache Invalidation (FR-QBANK-12)**:
  - When an admin updates `question_text` or any `option_text` in `QuestionService.updateQuestion`, all cached explanations for that `question_id` are automatically deleted in the same transaction.
  - Changes to topic, difficulty, or metadata do **not** invalidate the explanation cache.
- **Graceful Degradation (FR-ANA-06)**:
  - If the AI provider is unavailable or times out, returns HTTP 503 with `{ "code": "AI_UNAVAILABLE" }`.
  - Standard quiz results, answer breakdowns, and teacher-authored question explanations remain fully functional.

### B. AI Study Advice (FR-ANA-02, FR-ANA-03, FR-ANA-04, BR-22)

- **Endpoint**: `GET /api/me/study-advice` (Student only)
- **Response**: `{ "adviceText": "...", "recommendedItems": [...], "generatedAt": "..." }` (or `204 No Content` if none exists yet).
- **Background Event Listener**:
  - Listens to `GradedAnswersEvent` via `StudyAdviceEventListener` with `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` and `@Async`.
  - Skips silently if:
    1. Student is inactive or unverified.
    2. Student has no calculated chapter performance level (all chapters `INSUFFICIENT_DATA`).
    3. Less than 60 minutes (configurable via `AI_LIMIT_STUDY_ADVICE_MIN_INTERVAL_MINUTES`) have passed since the previous generation.
- **Candidate Grounding & Validation**:
  - Reuses rule-based candidates directly from `RecommendationService.getAdviceCandidates` and `RecommendationService.getNextRecommendation`.
  - No student identifiers, names, or raw attempt rows are sent to the AI prompt (aggregated performance summaries only).
  - AI picks 1 to 3 candidate keys. Every returned key is strictly validated against the candidate list; any hallucinated keys are filtered out.
  - If zero valid keys remain, falls back to the top rule-based candidate.
- **Persistence (`student_ai_advice`)**:
  - Single row per student (upserted with latest advice text and validated recommended items JSONB).
  - Prompts are never stored.
  - Automatically surfaced in `RecommendationService.getOverview` (`advice` field) and displayed in the student learning hub and dashboard.

