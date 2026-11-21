package com.allearning.backend.learning.generation.validator;

import com.allearning.backend.learning.entity.QuestionDifficulty;
import com.allearning.backend.learning.generation.config.QuestionGenerationConfig;
import com.allearning.backend.learning.generation.dto.RawGeneratedQuestion;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class QuestionGenerationValidator {

    private final QuestionGenerationConfig config;

    public QuestionGenerationValidator(QuestionGenerationConfig config) {
        this.config = config;
    }

    public ValidationResult validate(
            RawGeneratedQuestion raw,
            String normalizedDocumentText,
            Set<String> normalizedExistingQuestions,
            Set<String> normalizedJobQuestions
    ) {
        if (raw == null) {
            return ValidationResult.invalid("Question object is null");
        }

        // 1. Question text non-empty and sane length
        if (raw.text() == null || raw.text().isBlank()) {
            return ValidationResult.invalid("Question text is empty or blank");
        }
        String cleanQuestionText = raw.text().trim();
        if (cleanQuestionText.length() > 1000) {
            return ValidationResult.invalid("Question text exceeds maximum length of 1000 characters");
        }

        // 2. Visual reference check (figure, diagram, image, chart, table, shown above/below)
        if (QuestionTextNormalizer.containsVisualReference(cleanQuestionText)) {
            return ValidationResult.invalid("Question text references visual figures, diagrams, tables, or images");
        }

        // 3. Option count check
        int requiredOptionsCount = config.getOptionsPerQuestion();
        List<String> rawOptions = raw.options();
        if (rawOptions == null || rawOptions.size() != requiredOptionsCount) {
            return ValidationResult.invalid("Question must have exactly " + requiredOptionsCount + " options (found: "
                    + (rawOptions == null ? 0 : rawOptions.size()) + ")");
        }

        // 4. Options validation (non-empty, length, distinct, visual reference check)
        List<String> cleanedOptions = new ArrayList<>(rawOptions.size());
        Set<String> normalizedOptionsSet = new HashSet<>();

        for (int i = 0; i < rawOptions.size(); i++) {
            String opt = rawOptions.get(i);
            if (opt == null || opt.isBlank()) {
                return ValidationResult.invalid("Option " + (i + 1) + " is empty or blank");
            }
            String cleanOpt = opt.trim();
            if (cleanOpt.length() > 500) {
                return ValidationResult.invalid("Option " + (i + 1) + " exceeds maximum length of 500 characters");
            }
            if (QuestionTextNormalizer.containsVisualReference(cleanOpt)) {
                return ValidationResult.invalid("Option " + (i + 1) + " references visual figures, diagrams, or images");
            }

            String normOpt = QuestionTextNormalizer.normalize(cleanOpt);
            if (!normalizedOptionsSet.add(normOpt)) {
                return ValidationResult.invalid("Options contain duplicates or identical text after normalization: '" + cleanOpt + "'");
            }
            cleanedOptions.add(cleanOpt);
        }

        // 5. Correct index check
        Integer correctIndex = raw.resolveCorrectIndex();
        if (correctIndex == null || correctIndex < 0 || correctIndex >= cleanedOptions.size()) {
            return ValidationResult.invalid("Question must specify a valid correct option index between 0 and "
                    + (cleanedOptions.size() - 1) + " (received: " + raw.correctIndex() + ")");
        }

        // 6. Difficulty check
        QuestionDifficulty difficulty;
        if (raw.difficulty() == null || raw.difficulty().isBlank()) {
            difficulty = QuestionDifficulty.MEDIUM;
        } else {
            try {
                difficulty = QuestionDifficulty.valueOf(raw.difficulty().trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                return ValidationResult.invalid("Invalid question difficulty: " + raw.difficulty() + " (allowed: EASY, MEDIUM, HARD)");
            }
        }

        // 7. Excerpt check (must appear verbatim in document after normalization)
        if (raw.excerpt() == null || raw.excerpt().isBlank()) {
            return ValidationResult.invalid("Supporting source excerpt is missing or blank");
        }
        String cleanExcerpt = raw.excerpt().trim();
        if (!QuestionTextNormalizer.isExcerptInDocument(cleanExcerpt, normalizedDocumentText)) {
            return ValidationResult.invalid("Source excerpt was not found in the chapter document text");
        }

        // 8. Duplicate question check against existing questions and this job
        String normalizedQuestion = QuestionTextNormalizer.normalize(cleanQuestionText);
        if (normalizedExistingQuestions.contains(normalizedQuestion)) {
            return ValidationResult.invalid("Question text duplicates an existing question in this chapter");
        }
        if (normalizedJobQuestions.contains(normalizedQuestion)) {
            return ValidationResult.invalid("Question text duplicates another question generated in this job");
        }

        // 9. Explanation check (plain text, required when requireExplanation=true, max explanationMaxChars)
        String rawExplanation = raw.explanation();
        String cleanExplanation = null;
        if (rawExplanation != null) {
            cleanExplanation = rawExplanation.replaceAll("<[^>]*>", "").trim();
        }

        if (config.isRequireExplanation()) {
            if (cleanExplanation == null || cleanExplanation.isBlank()) {
                return ValidationResult.invalid("Question explanation is required but was empty or blank");
            }
        }

        if (cleanExplanation != null && cleanExplanation.length() > config.getExplanationMaxChars()) {
            return ValidationResult.invalid("Question explanation exceeds maximum length of "
                    + config.getExplanationMaxChars() + " characters (length: " + cleanExplanation.length() + ")");
        }

        // 10. Topic presence check
        String rawTopic = (raw.topic() != null) ? raw.topic().trim() : null;

        return ValidationResult.valid(new ValidationResult.ValidatedQuestionData(
                cleanQuestionText,
                cleanedOptions,
                correctIndex,
                (cleanExplanation != null && !cleanExplanation.isBlank()) ? cleanExplanation : null,
                rawTopic,
                difficulty,
                cleanExcerpt
        ));
    }
}
