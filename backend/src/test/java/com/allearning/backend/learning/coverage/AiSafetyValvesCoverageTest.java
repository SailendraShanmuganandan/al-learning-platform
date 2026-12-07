package com.allearning.backend.learning.coverage;

import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.allearning.backend.ai.guard.AiPiiGuard;
import com.allearning.backend.ai.provider.AiProvider;
import com.allearning.backend.ai.provider.AiProviderResponse;
import com.allearning.backend.ai.dto.AiCallOptions;
import com.allearning.backend.ai.guard.AiPromptBuilder;
import com.allearning.backend.ai.service.AiService;
import com.allearning.backend.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.lang.reflect.Field;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Row 13: AiService safety valves against the real ai_usage_log table:
 * kill switch, global daily cap that resets at midnight in the configured
 * timezone (time is controlled through stored createdAt values), and the
 * usage log holding no prompt/response text.
 */
class AiSafetyValvesCoverageTest extends LearningIntegrationTestSupport {

    private static final ZoneId ZONE = ZoneId.of("America/Los_Angeles");

    private AiService service(boolean enabled, int cap, AiProvider provider) {
        AiConfig config = mock(AiConfig.class);
        when(config.isEnabled()).thenReturn(enabled);
        when(config.getGlobalDailyCallCap()).thenReturn(cap);
        when(config.getDailyCapTimezone()).thenReturn(ZONE.getId());
        when(config.getDefaultTimeout()).thenReturn(java.time.Duration.ofSeconds(5));
        when(config.getMaxOutputTokens()).thenReturn(100);
        return new AiService(provider, config, new AiPiiGuard(), new AiPromptBuilder(), aiUsageLogs);
    }

    private AiProvider okProvider() {
        AiProvider p = mock(AiProvider.class);
        when(p.generateCompletion(any(), any(), any(), any(), any())).thenReturn(new AiProviderResponse("ok", 3, 2));
        return p;
    }

    private void usageAt(OffsetDateTime at) {
        AiUsageLog log = new AiUsageLog(null, AiFeature.EXPLANATION_GENERATION, 1, 1);
        try {
            Field f = AiUsageLog.class.getDeclaredField("createdAt");
            f.setAccessible(true);
            f.set(log, at);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        aiUsageLogs.save(log);
    }

    private static OffsetDateTime startOfTodayInZone() {
        return ZonedDateTime.now(ZONE).toLocalDate().atStartOfDay(ZONE).toOffsetDateTime();
    }

    @Test
    @DisplayName("Kill switch: AI_ENABLED=false throws AI_DISABLED before the provider is called and logs nothing")
    void killSwitch() {
        AiProvider provider = okProvider();

        assertThatThrownBy(() -> service(false, 0, provider).call(AiFeature.EXPLANATION_GENERATION, 1L, "s", "u", AiCallOptions.defaults()))
                .isInstanceOfSatisfying(AiUnavailableException.class, e -> assertThat(e.getErrorCode()).isEqualTo("AI_DISABLED"));
        verify(provider, never()).generateCompletion(any(), any(), any(), any(), any());
        assertThat(aiUsageLogs.count()).isZero();
    }

    // BUG: docs/SRS_CHANGES_v1.3.md says that with AI_ENABLED=false "all AI
    // calls fail immediately with HTTP 409 (AI_DISABLED)". GlobalExceptionHandler
    // maps every AiUnavailableException, including AI_DISABLED, to 503 (and the
    // existing AiSafetyHttpIntegrationTest asserts 503). Suggested fix: map code
    // AI_DISABLED to 409 in handleAiUnavailable (or amend the SRS).
    @Test
    @Disabled("BUG: AI_DISABLED is returned as 503, the SRS says 409 — see comment")
    @DisplayName("SRS v1.3: AI_DISABLED is HTTP 409")
    void killSwitchIs409() {
        var response = new GlobalExceptionHandler().handleAiUnavailable(new AiUnavailableException("disabled", "AI_DISABLED"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    @DisplayName("Daily cap: AI_DAILY_CAP_REACHED before calling the provider once today's calls reach the cap")
    void capReached() {
        OffsetDateTime start = startOfTodayInZone();
        usageAt(start.plusSeconds(1));
        usageAt(start.plusSeconds(2));
        AiProvider provider = okProvider();

        assertThatThrownBy(() -> service(true, 2, provider).call(AiFeature.EXPLANATION_GENERATION, 1L, "s", "u", AiCallOptions.defaults()))
                .isInstanceOfSatisfying(AiUnavailableException.class, e -> assertThat(e.getErrorCode()).isEqualTo("AI_DAILY_CAP_REACHED"));
        verify(provider, never()).generateCompletion(any(), any(), any(), any(), any());
        assertThat(aiUsageLogs.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("Daily cap resets at midnight in the configured timezone: yesterday's calls don't count")
    void capResetsAtMidnightInConfiguredZone() {
        OffsetDateTime start = startOfTodayInZone();
        usageAt(start.minusSeconds(1));   // 23:59:59 yesterday in Los Angeles
        usageAt(start.minusHours(3));
        usageAt(start.plusSeconds(1));    // today
        AiService service = service(true, 2, okProvider());

        assertThat(service.countCallsToday()).isEqualTo(1);
        assertThat(service.call(AiFeature.EXPLANATION_GENERATION, 1L, "s", "u", AiCallOptions.defaults())).isEqualTo("ok");
        assertThat(service.countCallsToday()).isEqualTo(2);
    }

    @Test
    @DisplayName("A cap of 0 disables the cap")
    void zeroCapIsUnlimited() {
        OffsetDateTime start = startOfTodayInZone();
        for (int i = 0; i < 5; i++) usageAt(start.plusSeconds(i + 1));

        assertThat(service(true, 0, okProvider()).call(AiFeature.EXPLANATION_GENERATION, 1L, "s", "u", AiCallOptions.defaults())).isEqualTo("ok");
    }

    @Test
    @DisplayName("Every call (success or failure) writes one usage row with tokens only — no prompt or response text")
    void usageLogHoldsNoText() {
        AiProvider failing = mock(AiProvider.class);
        when(failing.generateCompletion(any(), any(), any(), any(), any())).thenThrow(new RuntimeException("boom"));

        service(true, 0, okProvider()).call(AiFeature.EXPLANATION_GENERATION, 9L, "s", "PROMPT-SECRET", AiCallOptions.defaults());
        assertThatThrownBy(() -> service(true, 0, failing).call(AiFeature.EXPLANATION_GENERATION, 9L, "s", "PROMPT-SECRET", AiCallOptions.defaults()))
                .isInstanceOf(AiUnavailableException.class);

        assertThat(aiUsageLogs.count()).isEqualTo(2);
        assertThat(Arrays.stream(AiUsageLog.class.getDeclaredFields()).filter(f -> f.getType() == String.class))
                .as("ai_usage_log must not have any text column for prompts/responses/keys")
                .isEmpty();
    }
}
