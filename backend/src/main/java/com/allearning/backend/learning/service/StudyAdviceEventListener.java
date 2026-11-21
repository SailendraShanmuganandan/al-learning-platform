package com.allearning.backend.learning.service;

import com.allearning.backend.learning.event.GradedAnswersEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listens for graded activity submissions and triggers background AI study advice generation (FR-ANA-02, BR-22).
 * Runs asynchronously after the submission transaction commits successfully.
 */
@Component
public class StudyAdviceEventListener {

    private static final Logger log = LoggerFactory.getLogger(StudyAdviceEventListener.class);

    private final StudyAdviceService studyAdviceService;
    private final boolean studentFeaturesEnabled;

    public StudyAdviceEventListener(
            StudyAdviceService studyAdviceService,
            @org.springframework.beans.factory.annotation.Value("${app.ai.student-features-enabled:false}") boolean studentFeaturesEnabled
    ) {
        this.studyAdviceService = studyAdviceService;
        this.studentFeaturesEnabled = studentFeaturesEnabled;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onGradedAnswers(GradedAnswersEvent event) {
        if (!studentFeaturesEnabled) {
            return;
        }

        if (event == null || event.userId() == null) {
            return;
        }

        try {
            log.debug("Graded activity committed for user {}. Triggering AI study advice evaluation.", event.userId());
            studyAdviceService.generateAdviceIfEligible(event.userId());
        } catch (Exception e) {
            // Must NEVER throw or disrupt anything
            log.warn("Error during async study advice generation for user {}: {}", event.userId(), e.getMessage());
        }
    }
}
