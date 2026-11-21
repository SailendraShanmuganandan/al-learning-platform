-- V20: Create AI student features tables (Mistake Explanation Cache and Student AI Advice)
-- SRS FR-ANA-05, FR-ANA-06, FR-QBANK-12, FR-ANA-02, FR-ANA-03, FR-ANA-04, BR-22
-- Prompts are NEVER stored. Only AI-generated output is persisted.

CREATE TABLE ai_explanation_cache (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    question_id        BIGINT NOT NULL REFERENCES questions(question_id) ON DELETE CASCADE,
    selected_option_id BIGINT NOT NULL REFERENCES question_options(option_id) ON DELETE CASCADE,
    explanation_text   TEXT NOT NULL,
    language           VARCHAR(10) NOT NULL DEFAULT 'EN',
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ai_explanation_cache_question_option UNIQUE (question_id, selected_option_id)
);

CREATE INDEX idx_ai_explanation_cache_question_id
    ON ai_explanation_cache (question_id);

CREATE TABLE student_ai_advice (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id        BIGINT NOT NULL UNIQUE REFERENCES users(user_id) ON DELETE CASCADE,
    advice_text       TEXT NOT NULL,
    recommended_items JSONB NOT NULL DEFAULT '[]'::jsonb,
    generated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_student_ai_advice_student_id
    ON student_ai_advice (student_id);
