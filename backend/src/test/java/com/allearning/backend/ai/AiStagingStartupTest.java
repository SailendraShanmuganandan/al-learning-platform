package com.allearning.backend.ai;

import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.provider.MockAiProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiStagingStartupTest {

    private final MockAiProvider mockAiProvider = new MockAiProvider(false);

    @Test
    @DisplayName("In staging profile, startup fails with IllegalStateException if provider is not mock and key is missing")
    void shouldFailStartupInStagingWhenKeyMissing() {
        Environment env = mock(Environment.class);
        when(env.matchesProfiles("staging")).thenReturn(true);

        AiConfig config = new AiConfig(
                "openai-compatible",
                "https://api.openai.com/v1",
                "", // missing key
                "gpt-4o-mini",
                30,
                2048,
                env,
                mockAiProvider
        );

        IllegalStateException ex = assertThrows(IllegalStateException.class, config::validateConfiguration);
        assertTrue(ex.getMessage().contains("In 'staging' profile"));
    }

    @Test
    @DisplayName("In staging profile, startup fails with IllegalStateException if provider is not mock and baseUrl is missing")
    void shouldFailStartupInStagingWhenBaseUrlMissing() {
        Environment env = mock(Environment.class);
        when(env.matchesProfiles("staging")).thenReturn(true);

        AiConfig config = new AiConfig(
                "openai-compatible",
                "", // missing base URL
                "sk-test-secret-key",
                "gpt-4o-mini",
                30,
                2048,
                env,
                mockAiProvider
        );

        IllegalStateException ex = assertThrows(IllegalStateException.class, config::validateConfiguration);
        assertTrue(ex.getMessage().contains("In 'staging' profile"));
    }

    @Test
    @DisplayName("In staging profile, startup succeeds when provider is mock even if key and URL are blank")
    void shouldSucceedInStagingWhenMockProvider() {
        Environment env = mock(Environment.class);
        when(env.matchesProfiles("staging")).thenReturn(true);

        AiConfig config = new AiConfig(
                "mock",
                "",
                "",
                "gpt-4o-mini",
                30,
                2048,
                env,
                mockAiProvider
        );

        assertDoesNotThrow(config::validateConfiguration);
    }
}
