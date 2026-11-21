package com.allearning.backend.ai.exception;

/**
 * Thrown when an AI provider fails, times out, is disabled, or returns empty/invalid output (FR-AI-06).
 * Mapped globally to HTTP 503 Service Unavailable with code AI_UNAVAILABLE.
 */
public class AiUnavailableException extends RuntimeException {

    private final String errorCode;

    public AiUnavailableException() {
        this("AI service is currently unavailable. Please try again later.");
    }

    public AiUnavailableException(String message) {
        super(message);
        this.errorCode = "AI_UNAVAILABLE";
    }

    public AiUnavailableException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = "AI_UNAVAILABLE";
    }

    public AiUnavailableException(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode != null ? errorCode : "AI_UNAVAILABLE";
    }

    public AiUnavailableException(String message, String errorCode, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode != null ? errorCode : "AI_UNAVAILABLE";
    }

    public String getErrorCode() {
        return errorCode;
    }
}
