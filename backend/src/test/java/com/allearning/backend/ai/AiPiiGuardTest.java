package com.allearning.backend.ai;

import com.allearning.backend.ai.guard.AiPiiGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiPiiGuardTest {

    private final AiPiiGuard piiGuard = new AiPiiGuard();

    @Test
    @DisplayName("PII guard strips standard and sub-addressed emails")
    void shouldRedactEmailAddresses() {
        String input = "Please contact me at student.test@domain.com or user+alias@sub.domain.lk for queries.";
        String result = piiGuard.sanitize(input);

        assertFalse(result.contains("student.test@domain.com"));
        assertFalse(result.contains("user+alias@sub.domain.lk"));
        assertTrue(result.contains(AiPiiGuard.REDACTED_EMAIL));
    }

    @Test
    @DisplayName("PII guard strips international and local phone numbers")
    void shouldRedactPhoneNumbers() {
        String input = "Call me on +94771234567 or 0771234567 or +1 (555) 123-4567 immediately.";
        String result = piiGuard.sanitize(input);

        assertFalse(result.contains("+94771234567"));
        assertFalse(result.contains("0771234567"));
        assertFalse(result.contains("(555) 123-4567"));
        assertTrue(result.contains(AiPiiGuard.REDACTED_PHONE));
    }

    @Test
    @DisplayName("PII guard leaves safe educational content intact")
    void shouldLeaveSafeContentIntact() {
        String input = "What is the bandwidth of a transmission channel using QAM-64 modulation?";
        String result = piiGuard.sanitize(input);

        assertEquals(input, result);
    }
}
