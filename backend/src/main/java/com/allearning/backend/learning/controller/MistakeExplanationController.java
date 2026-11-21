package com.allearning.backend.learning.controller;

import com.allearning.backend.learning.dto.MistakeExplanationRequest;
import com.allearning.backend.learning.dto.MistakeExplanationResponse;
import com.allearning.backend.learning.service.LearningUserLookupService;
import com.allearning.backend.learning.service.MistakeExplanationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/questions")
public class MistakeExplanationController {

    private final MistakeExplanationService mistakeExplanationService;
    private final LearningUserLookupService userLookupService;
    private final boolean studentFeaturesEnabled;

    public MistakeExplanationController(
            MistakeExplanationService mistakeExplanationService,
            LearningUserLookupService userLookupService,
            @org.springframework.beans.factory.annotation.Value("${app.ai.student-features-enabled:false}") boolean studentFeaturesEnabled
    ) {
        this.mistakeExplanationService = mistakeExplanationService;
        this.userLookupService = userLookupService;
        this.studentFeaturesEnabled = studentFeaturesEnabled;
    }

    @PostMapping("/{questionId}/mistake-explanation")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<MistakeExplanationResponse> getMistakeExplanation(
            @PathVariable Long questionId,
            @Valid @RequestBody MistakeExplanationRequest request,
            Authentication authentication
    ) {
        if (!studentFeaturesEnabled) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student AI features are disabled");
        }
        Long userId = extractUserId(authentication);
        MistakeExplanationResponse response = mistakeExplanationService.getMistakeExplanation(
                questionId,
                request.selectedOptionId(),
                userId
        );
        return ResponseEntity.ok(response);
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
