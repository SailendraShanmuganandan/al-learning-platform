package com.allearning.backend.learning.generation.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RawGeneratedQuestion(
        @JsonAlias({"questionText", "question"})
        String text,

        List<String> options,

        @JsonAlias({"correctOption", "correct_index", "correctAnswer", "answerIndex"})
        Object correctIndex,

        String explanation,

        @JsonAlias({"topicName", "topic_name"})
        String topic,

        String difficulty,

        @JsonAlias({"sourceExcerpt", "quote", "verbatimExcerpt"})
        String excerpt
) {
    /**
     * Resolves 0-based integer index from integer or letter ("A" -> 0, "B" -> 1, etc.).
     */
    public Integer resolveCorrectIndex() {
        if (correctIndex == null) return null;
        if (correctIndex instanceof Number num) {
            return num.intValue();
        }
        String str = correctIndex.toString().trim();
        try {
            return Integer.parseInt(str);
        } catch (NumberFormatException ignored) {}

        if (str.length() == 1) {
            char c = Character.toUpperCase(str.charAt(0));
            if (c >= 'A' && c <= 'Z') {
                return c - 'A';
            }
        }
        return null;
    }
}
