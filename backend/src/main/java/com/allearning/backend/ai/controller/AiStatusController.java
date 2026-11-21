package com.allearning.backend.ai.controller;

import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.dto.AiStatusResponse;
import com.allearning.backend.ai.provider.AiProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller exposing lightweight AI availability status for authenticated clients.
 * Never leaks API keys, endpoints, or model configuration.
 */
@RestController
@RequestMapping("/api/ai")
public class AiStatusController {

    private final AiProvider aiProvider;
    private final AiConfig aiConfig;
    private final boolean studentFeaturesEnabled;

    public AiStatusController(
            AiProvider aiProvider,
            AiConfig aiConfig,
            @org.springframework.beans.factory.annotation.Value("${app.ai.student-features-enabled:false}") boolean studentFeaturesEnabled
    ) {
        this.aiProvider = aiProvider;
        this.aiConfig = aiConfig;
        this.studentFeaturesEnabled = studentFeaturesEnabled;
    }

    /**
     * GET /api/ai/status
     * Returns {available: boolean, provider: "mock"|"live", studentFeaturesEnabled: boolean}
     */
    @GetMapping("/status")
    public ResponseEntity<AiStatusResponse> getStatus() {
        boolean available = aiConfig.isEnabled() && aiProvider.isAvailable();
        String providerType = "mock".equalsIgnoreCase(aiProvider.getProviderName()) ? "mock" : "live";
        return ResponseEntity.ok(new AiStatusResponse(available, providerType, studentFeaturesEnabled));
    }
}
