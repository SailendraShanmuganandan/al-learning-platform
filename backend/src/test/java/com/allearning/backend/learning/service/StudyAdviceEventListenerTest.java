package com.allearning.backend.learning.service;

import com.allearning.backend.learning.event.GradedAnswersEvent;
import com.allearning.backend.learning.event.GradedSourceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Student AI disabled: the advice listener must not reach the AI layer. */
class StudyAdviceEventListenerTest {

    private final GradedAnswersEvent event = new GradedAnswersEvent(7L, GradedSourceType.CHAPTER_QUIZ, 1L, null,
            OffsetDateTime.now(), List.of(new GradedAnswersEvent.GradedAnswerItem(1L, 1L, null, false)));

    @Test
    @DisplayName("Disabled: no call to StudyAdviceService (and so none to AiService)")
    void disabledMakesNoCall() {
        StudyAdviceService advice = mock(StudyAdviceService.class);

        new StudyAdviceEventListener(advice, false).onGradedAnswers(event);

        verifyNoInteractions(advice);
    }

    @Test
    @DisplayName("Enabled: advice generation is requested for the user")
    void enabledRequestsAdvice() {
        StudyAdviceService advice = mock(StudyAdviceService.class);

        new StudyAdviceEventListener(advice, true).onGradedAnswers(event);

        verify(advice).generateAdviceIfEligible(7L);
    }

    @Test
    @DisplayName("Enabled: failures never propagate to the submission")
    void enabledSwallowsFailures() {
        StudyAdviceService advice = mock(StudyAdviceService.class);
        doThrow(new IllegalStateException("provider down")).when(advice).generateAdviceIfEligible(7L);

        assertThatCode(() -> new StudyAdviceEventListener(advice, true).onGradedAnswers(event)).doesNotThrowAnyException();
    }
}
