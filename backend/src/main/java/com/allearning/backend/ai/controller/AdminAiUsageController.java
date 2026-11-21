package com.allearning.backend.ai.controller;

import com.allearning.backend.ai.dto.AdminAiUsageResponse;
import com.allearning.backend.ai.service.AdminAiUsageService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Admin management endpoint for inspecting platform-wide AI usage metrics (FR-AI-01, FR-AI-07).
 * Protected by Spring Security (ADMIN role required).
 */
@RestController
@RequestMapping("/api/admin/ai-usage")
public class AdminAiUsageController {

    private final AdminAiUsageService adminAiUsageService;

    public AdminAiUsageController(AdminAiUsageService adminAiUsageService) {
        this.adminAiUsageService = adminAiUsageService;
    }

    /**
     * GET /api/admin/ai-usage?from=&to=
     * Returns aggregate daily metrics, feature totals, token sums, and provider status.
     * Never exposes API keys.
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminAiUsageResponse> getAiUsageReport(
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        AdminAiUsageResponse response = adminAiUsageService.getUsageReport(from, to);
        return ResponseEntity.ok(response);
    }
}
