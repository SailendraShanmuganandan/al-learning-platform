package com.allearning.backend.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Centralised exception handler that converts exceptions into consistent
 * JSON error responses. Every error response body has the shape:
 * <pre>
 * {
 *   "timestamp": "...",
 *   "status": 4xx / 5xx,
 *   "error": "Short description",
 *   "message": "Human-readable detail",
 *   "fields": { ... }   // only present for validation errors
 * }
 * </pre>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    // --- Learning exceptions (409, 400) ---

    @ExceptionHandler(com.allearning.backend.learning.exception.GradingValidationException.class)
    public ResponseEntity<Map<String, Object>> handleGradingValidation(
            com.allearning.backend.learning.exception.GradingValidationException ex) {

        Map<String, Object> body = errorBody(ex.getStatus(), ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        if (ex.getDetails() != null) {
            body.putAll(ex.getDetails());
        }
        return ResponseEntity
                .status(ex.getStatus())
                .body(body);
    }

    @ExceptionHandler(com.allearning.backend.learning.exception.NotAnsweredByUserException.class)
    public ResponseEntity<Map<String, Object>> handleNotAnsweredByUser(
            com.allearning.backend.learning.exception.NotAnsweredByUserException ex) {

        Map<String, Object> body = errorBody(HttpStatus.FORBIDDEN, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(body);
    }

    @ExceptionHandler(com.allearning.backend.learning.exception.LearningConflictException.class)
    public ResponseEntity<Map<String, Object>> handleLearningConflict(
            com.allearning.backend.learning.exception.LearningConflictException ex) {

        Map<String, Object> body = errorBody(HttpStatus.CONFLICT, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(body);
    }

    @ExceptionHandler(com.allearning.backend.learning.exception.NotEnoughQuestionsException.class)
    public ResponseEntity<Map<String, Object>> handleNotEnoughQuestions(
            com.allearning.backend.learning.exception.NotEnoughQuestionsException ex) {

        Map<String, Object> body = errorBody(HttpStatus.CONFLICT, "NOT_ENOUGH_QUESTIONS", ex.getMessage());
        body.put("code", "NOT_ENOUGH_QUESTIONS");
        body.put("requested", ex.getRequested());
        body.put("found", ex.getFound());
        if (ex.getChapterId() != null) {
            body.put("chapterId", ex.getChapterId());
        }
        body.put("reason", ex.getReason());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(body);
    }

    // --- Validation errors (400 / 422) ---

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MethodArgumentNotValidException ex) {

        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(fe.getField(), fe.getDefaultMessage());
        }

        Map<String, Object> body = errorBody(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                "One or more fields have invalid values"
        );
        body.put("fields", fieldErrors);

        return ResponseEntity.badRequest().body(body);
    }

    // --- Duplicate-email conflict (409) ---

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<Map<String, Object>> handleEmailConflict(
            EmailAlreadyExistsException ex) {

        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(errorBody(HttpStatus.CONFLICT, "Conflict", ex.getMessage()));
    }

    // --- Shopping cart conflict (409) ---

    @ExceptionHandler(com.allearning.backend.commerce.exception.CartConflictException.class)
    public ResponseEntity<Map<String, Object>> handleCartConflict(
            com.allearning.backend.commerce.exception.CartConflictException ex) {

        Map<String, Object> body = errorBody(HttpStatus.CONFLICT, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(body);
    }

    // --- Class registration conflict (409) ---

    @ExceptionHandler(com.allearning.backend.classes.exception.ClassRegistrationConflictException.class)
    public ResponseEntity<Map<String, Object>> handleClassRegistrationConflict(
            com.allearning.backend.classes.exception.ClassRegistrationConflictException ex) {

        Map<String, Object> body = errorBody(HttpStatus.CONFLICT, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        if (ex.getDetails() != null) {
            body.putAll(ex.getDetails());
        }
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(body);
    }

    // --- Communication exceptions (409, 429) ---

    @ExceptionHandler(com.allearning.backend.communication.exception.InvalidTransitionException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidTransition(
            com.allearning.backend.communication.exception.InvalidTransitionException ex) {

        Map<String, Object> body = errorBody(HttpStatus.CONFLICT, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(body);
    }

    @ExceptionHandler(com.allearning.backend.communication.exception.RateLimitExceededException.class)
    public ResponseEntity<Map<String, Object>> handleRateLimitExceeded(
            com.allearning.backend.communication.exception.RateLimitExceededException ex) {

        Map<String, Object> body = errorBody(HttpStatus.TOO_MANY_REQUESTS, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.TOO_MANY_REQUESTS)
                .header(org.springframework.http.HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(body);
    }

    // --- Order / Checkout exceptions (400, 404, 409) ---

    @ExceptionHandler(com.allearning.backend.commerce.exception.OrderException.class)
    public ResponseEntity<Map<String, Object>> handleOrderException(
            com.allearning.backend.commerce.exception.OrderException ex) {

        Map<String, Object> body = errorBody(ex.getStatus(), ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        if (ex.getDetails() != null) {
            body.putAll(ex.getDetails());
        }
        return ResponseEntity
                .status(ex.getStatus())
                .body(body);
    }

    @ExceptionHandler(com.allearning.backend.commerce.exception.PaymentException.class)
    public ResponseEntity<Map<String, Object>> handlePaymentException(
            com.allearning.backend.commerce.exception.PaymentException ex) {

        Map<String, Object> body = errorBody(ex.getStatus(), ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        if (ex.getDetails() != null) {
            body.putAll(ex.getDetails());
        }
        return ResponseEntity
                .status(ex.getStatus())
                .body(body);
    }

    // --- Authentication & Account Exceptions ---

    @ExceptionHandler(org.springframework.security.authentication.BadCredentialsException.class)
    public ResponseEntity<Map<String, Object>> handleBadCredentials(
            org.springframework.security.authentication.BadCredentialsException ex) {

        return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(errorBody(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage()));
    }

    @ExceptionHandler(AccountDisabledException.class)
    public ResponseEntity<Map<String, Object>> handleAccountDisabled(
            AccountDisabledException ex) {

        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(errorBody(HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage()));
    }

    @ExceptionHandler(EmailNotVerifiedException.class)
    public ResponseEntity<Map<String, Object>> handleEmailNotVerified(
            EmailNotVerifiedException ex) {

        Map<String, Object> body = errorBody(HttpStatus.FORBIDDEN, ex.getErrorCode(), ex.getMessage());
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(
            IllegalArgumentException ex) {

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(errorBody(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage()));
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(
            org.springframework.web.server.ResponseStatusException ex) {

        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        return ResponseEntity
                .status(status)
                .body(errorBody(status, status.getReasonPhrase(), ex.getReason() != null ? ex.getReason() : ex.getMessage()));
    }

    // --- AI Integration Exceptions (503) ---

    @ExceptionHandler(com.allearning.backend.ai.exception.AiUnavailableException.class)
    public ResponseEntity<Map<String, Object>> handleAiUnavailable(
            com.allearning.backend.ai.exception.AiUnavailableException ex) {

        Map<String, Object> body = errorBody(
                HttpStatus.SERVICE_UNAVAILABLE,
                ex.getErrorCode(),
                ex.getMessage()
        );
        body.put("code", ex.getErrorCode());
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(body);
    }

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // --- Generic fallback (500) ---

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex) {
        log.error("Unhandled exception caught by GlobalExceptionHandler: ", ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(errorBody(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Internal Server Error",
                        "An unexpected error occurred"
                ));
    }

    // --- Helper ---

    private Map<String, Object> errorBody(HttpStatus status, String error, String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", OffsetDateTime.now().toString());
        body.put("status", status.value());
        body.put("error", error);
        body.put("message", message);
        return body;
    }
}
