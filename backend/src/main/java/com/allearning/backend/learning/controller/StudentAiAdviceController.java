package com.allearning.backend.learning.controller;

import com.allearning.backend.learning.dto.StudyAdviceResponse;
import com.allearning.backend.learning.service.LearningUserLookupService;
import com.allearning.backend.learning.service.StudyAdviceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

@RestController
public class StudentAiAdviceController {

    private final StudyAdviceService studyAdviceService;
    private final LearningUserLookupService userLookupService;
    private final boolean studentFeaturesEnabled;

    public StudentAiAdviceController(
            StudyAdviceService studyAdviceService,
            LearningUserLookupService userLookupService,
            @org.springframework.beans.factory.annotation.Value("${app.ai.student-features-enabled:false}") boolean studentFeaturesEnabled
    ) {
        this.studyAdviceService = studyAdviceService;
        this.userLookupService = userLookupService;
        this.studentFeaturesEnabled = studentFeaturesEnabled;
    }

    @GetMapping("/api/me/study-advice")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudyAdviceResponse> getStudyAdvice(Authentication authentication) {
        if (!studentFeaturesEnabled) {
            return ResponseEntity.noContent().build();
        }

        Long userId = extractUserId(authentication);
        Optional<StudyAdviceResponse> adviceOpt = studyAdviceService.getLatestAdvice(userId);

        if (adviceOpt.isEmpty()) {
            return ResponseEntity.noContent().build();
        }

        return ResponseEntity.ok(adviceOpt.get());
    }

    @GetMapping("/api/me/learning/advice")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<java.util.Map<String, Object>> getLearningAdvice(Authentication authentication) {
        if (!studentFeaturesEnabled) {
            java.util.Map<String, Object> resp = new java.util.HashMap<>();
            resp.put("advice", null);
            return ResponseEntity.ok(resp);
        }

        Long userId = extractUserId(authentication);
        String adviceText = studyAdviceService.getLatestAdvice(userId)
                .map(StudyAdviceResponse::adviceText)
                .orElse(null);

        java.util.Map<String, Object> resp = new java.util.HashMap<>();
        resp.put("advice", adviceText);
        return ResponseEntity.ok(resp);
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        String email = authentication.getName();
        Long userId = userLookupService.findUserIdByEmail(email);
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        }
        return userId;
    }
}
