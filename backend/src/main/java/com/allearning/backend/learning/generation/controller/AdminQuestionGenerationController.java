package com.allearning.backend.learning.generation.controller;

import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.generation.dto.JobStartRequest;
import com.allearning.backend.learning.generation.dto.QuestionGenerationJobResponse;
import com.allearning.backend.learning.generation.service.QuestionGenerationJobService;
import com.allearning.backend.learning.service.LearningUserLookupService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminQuestionGenerationController {

    private final QuestionGenerationJobService jobService;
    private final LearningUserLookupService userLookupService;

    public AdminQuestionGenerationController(
            QuestionGenerationJobService jobService,
            LearningUserLookupService userLookupService
    ) {
        this.jobService = jobService;
        this.userLookupService = userLookupService;
    }

    /**
     * POST /api/admin/chapters/{chapterId}/question-generation-jobs
     * Starts question generation using an existing document (JSON body).
     */
    @PostMapping(value = "/chapters/{chapterId}/question-generation-jobs", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<QuestionGenerationJobResponse> startJob(
            @PathVariable Long chapterId,
            @RequestBody JobStartRequest request,
            Authentication authentication
    ) {
        Long adminUserId = extractAdminUserId(authentication);
        QuestionGenerationJobResponse response = jobService.startJob(chapterId, request, adminUserId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    /**
     * POST /api/admin/chapters/{chapterId}/question-generation-jobs
     * Starts question generation by uploading an external file directly (multipart/form-data).
     */
    @PostMapping(value = "/chapters/{chapterId}/question-generation-jobs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<QuestionGenerationJobResponse> startJobWithFile(
            @PathVariable Long chapterId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "displayName", required = false) String displayName,
            @RequestParam(name = "isChatbotSource", defaultValue = "false") boolean isChatbotSource,
            @RequestParam(name = "questionCount", required = false) Integer questionCount,
            @RequestParam(name = "language", defaultValue = "EN") String language,
            Authentication authentication
    ) {
        Long adminUserId = extractAdminUserId(authentication);
        QuestionGenerationJobResponse response = jobService.startJobWithFile(
                chapterId,
                file,
                displayName,
                isChatbotSource,
                questionCount,
                language,
                adminUserId
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    /**
     * GET /api/admin/question-generation-jobs
     * Lists generation jobs, filterable by chapter and status.
     */
    @GetMapping("/question-generation-jobs")
    public ResponseEntity<Page<QuestionGenerationJobResponse>> listJobs(
            @RequestParam(name = "chapterId", required = false) Long chapterId,
            @RequestParam(name = "status", required = false) JobStatus status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size
    ) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<QuestionGenerationJobResponse> result = jobService.listJobs(chapterId, status, pageable);
        return ResponseEntity.ok(result);
    }

    /**
     * GET /api/admin/question-generation-jobs/{id}
     * Returns status and progress details of a single generation job.
     */
    @GetMapping("/question-generation-jobs/{id}")
    public ResponseEntity<QuestionGenerationJobResponse> getJob(@PathVariable Long id) {
        QuestionGenerationJobResponse job = jobService.getJob(id);
        return ResponseEntity.ok(job);
    }

    private Long extractAdminUserId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthenticated");
        }
        Long userId = userLookupService.findUserIdByEmail(authentication.getName());
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Admin user not found");
        }
        return userId;
    }
}
