package com.allearning.backend.ai.provider;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AI completion provider compatible with OpenAI chat completions API specification (FR-AI-01).
 * Supports OpenAI, Groq, Mistral, Ollama, DeepSeek, Together, vLLM, etc.
 * <p>
 * Security rule (SEC-16 / SEC-20):
 * Request bodies, response bodies, and API keys must NEVER be logged.
 */
public class OpenAiCompatibleProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleProvider.class);

    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final long minIntervalMs;
    private final int maxRetries;
    private final long retryBaseMs;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private long lastRequestTimeMs = 0;

    public OpenAiCompatibleProvider(String baseUrl, String apiKey, String model) {
        this(baseUrl, apiKey, model, 6500L, 3, 2000L, null);
    }

    public OpenAiCompatibleProvider(String baseUrl, String apiKey, String model, long minIntervalMs, int maxRetries, long retryBaseMs) {
        this(baseUrl, apiKey, model, minIntervalMs, maxRetries, retryBaseMs, null);
    }

    public OpenAiCompatibleProvider(String baseUrl, String apiKey, String model, long minIntervalMs, int maxRetries, long retryBaseMs, HttpClient httpClient) {
        this.baseUrl = baseUrl != null ? baseUrl.trim().replaceAll("/+$", "") : "";
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null && !model.isBlank() ? model.trim() : "gpt-3.5-turbo";
        this.minIntervalMs = minIntervalMs >= 0 ? minIntervalMs : 6500L;
        this.maxRetries = maxRetries >= 0 ? maxRetries : 3;
        this.retryBaseMs = retryBaseMs >= 0 ? retryBaseMs : 2000L;
        this.objectMapper = new ObjectMapper();
        this.httpClient = httpClient != null ? httpClient : HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public boolean isAvailable() {
        return !baseUrl.isBlank() && !apiKey.isBlank();
    }

    @Override
    public String getProviderName() {
        return "openai-compatible";
    }

    private synchronized void enforcePacingThrottle() {
        if (minIntervalMs <= 0) return;
        long now = System.currentTimeMillis();
        long elapsed = now - lastRequestTimeMs;
        if (elapsed < minIntervalMs) {
            long waitMs = minIntervalMs - elapsed;
            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AiUnavailableException("AI request interrupted during pacing throttle.");
            }
        }
        lastRequestTimeMs = System.currentTimeMillis();
    }

    @Override
    public AiProviderResponse generateCompletion(
            AiFeature feature,
            String systemPrompt,
            String untrustedUserContent,
            Integer maxOutputTokens,
            Duration timeout
    ) throws AiUnavailableException {

        if (!isAvailable()) {
            throw new AiUnavailableException("OpenAI-compatible AI provider is not fully configured (missing URL or API key).");
        }

        String endpoint = baseUrl.endsWith("/chat/completions")
                ? baseUrl
                : baseUrl + "/chat/completions";

        Map<String, Object> requestPayload = new HashMap<>();
        requestPayload.put("model", model);

        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        if (untrustedUserContent != null) {
            messages.add(Map.of("role", "user", "content", untrustedUserContent));
        }
        requestPayload.put("messages", messages);

        if (maxOutputTokens != null && maxOutputTokens > 0) {
            requestPayload.put("max_tokens", maxOutputTokens);
        }

        String requestBodyJson;
        try {
            requestBodyJson = objectMapper.writeValueAsString(requestPayload);
        } catch (Exception e) {
            throw new AiUnavailableException("Failed to serialize AI request payload", e);
        }

        Duration requestTimeout = timeout != null ? timeout : Duration.ofSeconds(30);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(requestTimeout)
                .POST(HttpRequest.BodyPublishers.ofString(requestBodyJson))
                .build();

        log.info("Dispatching AI request feature={} model={}", feature, model);

        int maxAttempts = Math.max(0, maxRetries);
        HttpResponse<String> response = null;
        Exception lastException = null;

        for (int attempt = 0; attempt <= maxAttempts; attempt++) {
            enforcePacingThrottle();

            try {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int statusCode = response.statusCode();

                // 200 OK: Success
                if (statusCode == 200) {
                    break;
                }

                // 400, 401, 403: Fail fast without retry
                if (statusCode == 400 || statusCode == 401 || statusCode == 403) {
                    log.warn("AI provider returned unrecoverable client status: {}. Failing immediately.", statusCode);
                    throw new AiUnavailableException("AI provider returned error status: " + statusCode);
                }

                // 429, 500, 502, 503: Transient error
                if (statusCode == 429 || statusCode == 500 || statusCode == 502 || statusCode == 503) {
                    if (attempt == maxAttempts) {
                        log.warn("All {} retries exhausted for AI provider. Last status: {}", maxAttempts, statusCode);
                        throw new AiUnavailableException("AI service is temporarily unavailable.");
                    }

                    long delayMs = calculateBackoff(attempt, response);
                    log.warn("AI provider returned status: {}. Retrying attempt {}/{} in {} ms...", statusCode, attempt + 1, maxAttempts, delayMs);
                    sleep(delayMs);
                    continue;
                }

                // Unexpected status code: fail
                log.warn("AI provider returned unexpected status: {}. Failing immediately.", statusCode);
                throw new AiUnavailableException("AI provider returned unexpected status: " + statusCode);

            } catch (AiUnavailableException e) {
                throw e;
            } catch (Exception e) {
                lastException = e;
                if (attempt == maxAttempts) {
                    log.warn("All {} retries exhausted after network error: {}", maxAttempts, e.getMessage());
                    throw new AiUnavailableException("Failed to obtain completion from AI provider.", e);
                }
                long delayMs = calculateBackoff(attempt, null);
                log.warn("AI provider call encountered error: {}. Retrying attempt {}/{} in {} ms...", e.getMessage(), attempt + 1, maxAttempts, delayMs);
                sleep(delayMs);
            }
        }

        if (response == null || response.statusCode() != 200) {
            throw new AiUnavailableException("AI provider failed after retries.", lastException);
        }

        try {
            String responseBody = response.body();
            if (responseBody == null || responseBody.isBlank()) {
                throw new AiUnavailableException("AI provider returned an empty response body.");
            }

            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw new AiUnavailableException("AI response contains no choices.");
            }

            String content = choices.get(0).path("message").path("content").asText();
            if (content == null || content.isBlank()) {
                throw new AiUnavailableException("AI response message content is empty.");
            }

            Integer inputTokens = null;
            Integer outputTokens = null;
            JsonNode usage = root.path("usage");
            if (!usage.isMissingNode()) {
                if (usage.has("prompt_tokens")) {
                    inputTokens = usage.get("prompt_tokens").asInt();
                }
                if (usage.has("completion_tokens")) {
                    outputTokens = usage.get("completion_tokens").asInt();
                }
            }

            return new AiProviderResponse(content.trim(), inputTokens, outputTokens);
        } catch (AiUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Failed to parse AI response: {}", e.getMessage());
            throw new AiUnavailableException("Failed to parse response from AI provider.", e);
        }
    }

    private long calculateBackoff(int attempt, HttpResponse<String> response) {
        long base = retryBaseMs > 0 ? retryBaseMs : 2000L;
        long delay = base * (1L << attempt) + (long) (Math.random() * 500);

        if (response != null) {
            Optional<String> retryAfter = response.headers().firstValue("Retry-After");
            if (retryAfter.isPresent()) {
                try {
                    long retrySec = Long.parseLong(retryAfter.get().trim());
                    if (retrySec > 0) {
                        delay = Math.max(delay, retrySec * 1000L);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        return delay;
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException("AI request interrupted during retry backoff.");
        }
    }
}
