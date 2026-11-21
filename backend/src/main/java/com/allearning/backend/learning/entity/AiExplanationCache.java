package com.allearning.backend.learning.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/**
 * Cache for AI-generated mistake explanations (FR-ANA-05, FR-ANA-06, FR-QBANK-12).
 * <p>
 * Keyed by (question_id, selected_option_id). Never stores prompts or student identifiers.
 * Only AI output is persisted.
 */
@Entity
@Table(
        name = "ai_explanation_cache",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_ai_explanation_cache_question_option",
                columnNames = {"question_id", "selected_option_id"}
        )
)
public class AiExplanationCache {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "selected_option_id", nullable = false)
    private Long selectedOptionId;

    @Column(name = "explanation_text", nullable = false, columnDefinition = "TEXT")
    private String explanationText;

    @Column(name = "language", nullable = false, length = 10)
    private String language = "EN";

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public AiExplanationCache() {}

    public AiExplanationCache(Long questionId, Long selectedOptionId, String explanationText, String language) {
        this.questionId = questionId;
        this.selectedOptionId = selectedOptionId;
        this.explanationText = explanationText;
        this.language = (language != null && !language.isBlank()) ? language.trim().toUpperCase() : "EN";
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getQuestionId() {
        return questionId;
    }

    public void setQuestionId(Long questionId) {
        this.questionId = questionId;
    }

    public Long getSelectedOptionId() {
        return selectedOptionId;
    }

    public void setSelectedOptionId(Long selectedOptionId) {
        this.selectedOptionId = selectedOptionId;
    }

    public String getExplanationText() {
        return explanationText;
    }

    public void setExplanationText(String explanationText) {
        this.explanationText = explanationText;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
