package com.allearning.backend.learning.service;

import com.allearning.backend.learning.config.LearningProperties;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Row 1: the performance bands must follow the configured
 * app.learning.weak-threshold / strong-threshold / trend settings.
 */
class PerformanceCalculatorConfigTest {

    private final PerformanceCalculator calculator = new PerformanceCalculator();

    private static List<Boolean> answers(int correct, int total) {
        List<Boolean> r = new ArrayList<>();
        for (int i = 0; i < total; i++) r.add(i < correct);
        return r;
    }

    @Test
    @DisplayName("Default thresholds: 0.49 WEAK, 0.50 DEVELOPING, 0.79 DEVELOPING, 0.80 STRONG")
    void defaultBands() {
        LearningProperties p = new LearningProperties();
        assertThat(calculator.calculate(answers(49, 100), 100, PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.WEAK);
        assertThat(calculator.calculate(answers(50, 100), 100, PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.DEVELOPING);
        assertThat(calculator.calculate(answers(79, 100), 100, PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.DEVELOPING);
        assertThat(calculator.calculate(answers(80, 100), 100, PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.STRONG);
    }

    @Test
    @DisplayName("Topic scope needs 3 answers, chapter scope 5")
    void minimumAnswersDependOnScope() {
        LearningProperties p = new LearningProperties();
        assertThat(calculator.calculate(answers(3, 3), PerformanceScope.TOPIC, p).level()).isEqualTo(PerformanceLevel.STRONG);
        assertThat(calculator.calculate(answers(3, 3), PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.INSUFFICIENT_DATA);
    }

    // BUG: PerformanceCalculator hardcodes 50/80 (`left < 50L * count`,
    // `left < 80L * count`) instead of using LearningProperties#getWeakThreshold
    // and #getStrongThreshold, so changing LEARNING_WEAK_THRESHOLD /
    // LEARNING_STRONG_THRESHOLD has no effect. Suggested fix: compare
    // correctCount * 1.0 / count against properties.getWeakThreshold() /
    // getStrongThreshold() (keeping integer-safe comparison by scaling).
    @Test
    @Disabled("BUG: configured weak/strong thresholds are ignored (hardcoded 50/80) — see comment")
    @DisplayName("A custom weak threshold of 0.60 makes 0.55 WEAK")
    void customThresholdsAreHonoured() {
        LearningProperties p = new LearningProperties();
        p.setWeakThreshold(0.60);
        p.setStrongThreshold(0.90);
        assertThat(calculator.calculate(answers(11, 20), PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.WEAK);
        assertThat(calculator.calculate(answers(17, 20), PerformanceScope.CHAPTER, p).level()).isEqualTo(PerformanceLevel.DEVELOPING);
    }

    // BUG: the trend block assumes a 20-answer window (subList(10, 20) on the
    // considered answers). With app.learning.accuracy-window below 20 and at
    // least that many answers it throws IndexOutOfBoundsException. It also
    // ignores trend-min-answers / trend-delta-points. Suggested fix: split the
    // considered window in halves and use the trend properties.
    @Test
    @Disabled("BUG: accuracy-window < 20 throws IndexOutOfBoundsException in the trend calculation — see comment")
    @DisplayName("A 10-answer window works")
    void smallerWindowDoesNotThrow() {
        LearningProperties p = new LearningProperties();
        p.setAccuracyWindow(10);
        assertThatCode(() -> calculator.calculate(answers(6, 10), PerformanceScope.CHAPTER, p)).doesNotThrowAnyException();
    }
}
