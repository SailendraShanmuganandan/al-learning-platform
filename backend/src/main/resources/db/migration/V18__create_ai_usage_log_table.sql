-- V18: Create AI usage log table (shared AI integration foundation, FR-AI-01, FR-AI-07, SEC-19, SEC-20)
-- Tracks aggregated token usage and rate-limiting history per user/feature.
-- Prompts and model responses must NEVER be stored in this table.

CREATE TABLE ai_usage_log (
    log_id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT NULL REFERENCES users(user_id) ON DELETE SET NULL,
    feature       VARCHAR(50) NOT NULL
                  CHECK (feature IN ('QUESTION_GENERATION', 'MISTAKE_EXPLANATION', 'STUDY_ADVICE', 'CHATBOT')),
    input_tokens  INTEGER NULL,
    output_tokens INTEGER NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Index for rolling-window rate-limiting queries per student & feature
CREATE INDEX idx_ai_usage_log_user_feature_created
    ON ai_usage_log (user_id, feature, created_at);

-- Index for admin usage reporting by date range
CREATE INDEX idx_ai_usage_log_created_at
    ON ai_usage_log (created_at);
