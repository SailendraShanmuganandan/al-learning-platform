-- V21: Add EXPLANATION_GENERATION to ai_usage_log feature check constraint (admin on-demand explanations)

ALTER TABLE ai_usage_log DROP CONSTRAINT IF EXISTS ai_usage_log_feature_check;
ALTER TABLE ai_usage_log ADD CONSTRAINT ai_usage_log_feature_check
    CHECK (feature IN ('QUESTION_GENERATION', 'MISTAKE_EXPLANATION', 'STUDY_ADVICE', 'CHATBOT', 'EXPLANATION_GENERATION'));
