package com.allearning.backend.learning.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/**
 * Stores the most recent AI-written study advice for each student (FR-ANA-02, FR-ANA-03, FR-ANA-04, BR-22).
 * <p>
 * One row per student (upserted). Prompts are never stored. Only the AI-generated advice text
 * and validated recommended item keys are persisted.
 */
@Entity
@Table(name = "student_ai_advice")
public class StudentAiAdvice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false, unique = true)
    private Long studentId;

    @Column(name = "advice_text", nullable = false, columnDefinition = "TEXT")
    private String adviceText;

    @Column(name = "recommended_items", nullable = false, columnDefinition = "JSONB")
    private String recommendedItems = "[]";

    @Column(name = "generated_at", nullable = false)
    private OffsetDateTime generatedAt;

    public StudentAiAdvice() {}

    public StudentAiAdvice(Long studentId, String adviceText, String recommendedItems, OffsetDateTime generatedAt) {
        this.studentId = studentId;
        this.adviceText = adviceText;
        this.recommendedItems = (recommendedItems != null && !recommendedItems.isBlank()) ? recommendedItems : "[]";
        this.generatedAt = (generatedAt != null) ? generatedAt : OffsetDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (generatedAt == null) {
            generatedAt = OffsetDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

    public String getAdviceText() {
        return adviceText;
    }

    public void setAdviceText(String adviceText) {
        this.adviceText = adviceText;
    }

    public String getRecommendedItems() {
        return recommendedItems;
    }

    public void setRecommendedItems(String recommendedItems) {
        this.recommendedItems = recommendedItems;
    }

    public OffsetDateTime getGeneratedAt() {
        return generatedAt;
    }

    public void setGeneratedAt(OffsetDateTime generatedAt) {
        this.generatedAt = generatedAt;
    }
}
