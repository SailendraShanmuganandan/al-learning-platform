package com.allearning.backend.ai.config;

import com.allearning.backend.ai.provider.AiProvider;
import com.allearning.backend.ai.provider.MockAiProvider;
import com.allearning.backend.ai.provider.OpenAiCompatibleProvider;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

import java.time.Duration;

/**
 * Spring configuration for the AI integration layer.
 * <p>
 * Supported providers: "mock" (default, free, deterministic) and "openai-compatible".
 * <p>
 * In the "staging" profile, startup will fail immediately if AI_PROVIDER is not mock
 * and AI_BASE_URL or AI_API_KEY is missing.
 */
@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    private final String providerType;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutSeconds;
    private final int maxOutputTokens;
    private final boolean enabled;
    private final int globalDailyCallCap;
    private final String dailyCapTimezone;
    private final long minIntervalMs;
    private final int maxRetries;
    private final long retryBaseMs;
    private final Environment environment;
    private final MockAiProvider mockAiProvider;

    public AiConfig(
            String providerType,
            String baseUrl,
            String apiKey,
            String model,
            int timeoutSeconds,
            int maxOutputTokens,
            Environment environment,
            MockAiProvider mockAiProvider
    ) {
        this(providerType, baseUrl, apiKey, model, timeoutSeconds, maxOutputTokens, true, 200, "America/Los_Angeles", 6500L, 3, 2000L, environment, mockAiProvider);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AiConfig(
            @Value("${app.ai.provider:mock}") String providerType,
            @Value("${app.ai.base-url:}") String baseUrl,
            @Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.model:gpt-3.5-turbo}") String model,
            @Value("${app.ai.timeout-seconds:30}") int timeoutSeconds,
            @Value("${app.ai.max-output-tokens:2048}") int maxOutputTokens,
            @Value("${app.ai.enabled:true}") boolean enabled,
            @Value("${app.ai.global-daily-call-cap:200}") int globalDailyCallCap,
            @Value("${app.ai.daily-cap-timezone:America/Los_Angeles}") String dailyCapTimezone,
            @Value("${app.ai.min-interval-ms:6500}") long minIntervalMs,
            @Value("${app.ai.max-retries:3}") int maxRetries,
            @Value("${app.ai.retry-base-ms:2000}") long retryBaseMs,
            Environment environment,
            MockAiProvider mockAiProvider
    ) {
        this.providerType = providerType != null ? providerType.trim().toLowerCase() : "mock";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null ? model.trim() : "gpt-3.5-turbo";
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 30;
        this.maxOutputTokens = maxOutputTokens > 0 ? maxOutputTokens : 2048;
        this.enabled = enabled;
        this.globalDailyCallCap = globalDailyCallCap >= 0 ? globalDailyCallCap : 200;
        this.dailyCapTimezone = (dailyCapTimezone != null && !dailyCapTimezone.isBlank())
                ? dailyCapTimezone.trim() : "America/Los_Angeles";
        this.minIntervalMs = minIntervalMs >= 0 ? minIntervalMs : 6500L;
        this.maxRetries = maxRetries >= 0 ? maxRetries : 3;
        this.retryBaseMs = retryBaseMs >= 0 ? retryBaseMs : 2000L;
        this.environment = environment;
        this.mockAiProvider = mockAiProvider;
    }

    @PostConstruct
    public void validateConfiguration() {
        boolean isStaging = environment.matchesProfiles("staging");
        boolean isMock = "mock".equals(providerType);

        if (isStaging && !isMock) {
            if (baseUrl.isBlank() || apiKey.isBlank()) {
                throw new IllegalStateException(
                        "Startup failed: In 'staging' profile, AI_BASE_URL and AI_API_KEY must be configured when AI_PROVIDER is not 'mock'."
                );
            }
        }

        log.info("Initialized AI configuration with provider='{}', model='{}', timeoutSeconds={}, enabled={}, dailyCap={}",
                providerType, model, timeoutSeconds, enabled, globalDailyCallCap);
    }

    @Bean
    @Primary
    public AiProvider aiProvider() {
        if ("openai-compatible".equalsIgnoreCase(providerType)) {
            return new OpenAiCompatibleProvider(baseUrl, apiKey, model, minIntervalMs, maxRetries, retryBaseMs);
        }
        return mockAiProvider;
    }

    public String getProviderType() {
        return providerType;
    }

    public Duration getDefaultTimeout() {
        return Duration.ofSeconds(timeoutSeconds);
    }

    public int getMaxOutputTokens() {
        return maxOutputTokens;
    }

    public String getModel() {
        return model;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getGlobalDailyCallCap() {
        return globalDailyCallCap;
    }

    public String getDailyCapTimezone() {
        return dailyCapTimezone;
    }

    public long getMinIntervalMs() {
        return minIntervalMs;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public long getRetryBaseMs() {
        return retryBaseMs;
    }
}
