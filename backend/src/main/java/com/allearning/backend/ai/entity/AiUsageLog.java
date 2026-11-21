package com.allearning.backend.ai.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/**
 * Audit log recording AI token usage and request metadata per user/feature.
 * <p>
 * SEC-19 / SEC-20 / FR-AI-01:
 * Prompts, inputs, and model outputs must NEVER be stored in this entity or table.
 */
@Entity
@Table(name = "ai_usage_log")
public class AiUsageLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long logId;

    @Column(name = "user_id")
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "feature", nullable = false, length = 50)
    private AiFeature feature;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public AiUsageLog() {}

    public AiUsageLog(Long userId, AiFeature feature, Integer inputTokens, Integer outputTokens) {
        this.userId = userId;
        this.feature = feature;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }

    public Long getLogId() {
        return logId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public AiFeature getFeature() {
        return feature;
    }

    public void setFeature(AiFeature feature) {
        this.feature = feature;
    }

    public Integer getInputTokens() {
        return inputTokens;
    }

    public void setInputTokens(Integer inputTokens) {
        this.inputTokens = inputTokens;
    }

    public Integer getOutputTokens() {
        return outputTokens;
    }

    public void setOutputTokens(Integer outputTokens) {
        this.outputTokens = outputTokens;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
