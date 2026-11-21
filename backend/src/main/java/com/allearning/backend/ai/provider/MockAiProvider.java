package com.allearning.backend.ai.provider;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, offline, zero-cost mock AI provider (default).
 * <p>
 * Returns plausible dynamic output tailored to each feature and supports
 * a failure mode via {@code AI_MOCK_FAIL=true} (or programmatically) to verify
 * graceful degradation (FR-AI-06).
 */
@Component
public class MockAiProvider implements AiProvider {

    private static final Pattern UNTRUSTED_TAG_PATTERN = Pattern.compile("(?s)<UNTRUSTED_USER_DATA>\\s*(.*?)\\s*</UNTRUSTED_USER_DATA>");
    private static final Pattern OPTIONS_COUNT_PATTERN = Pattern.compile("EXACTLY\\s+(\\d+)\\s+distinct", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOPIC_PATTERN = Pattern.compile("Existing topics:\\s*([^\\n]+)", Pattern.CASE_INSENSITIVE);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile boolean failMode;

    public MockAiProvider(@Value("${app.ai.mock.fail:false}") boolean failMode) {
        this.failMode = failMode;
    }

    public void setFailMode(boolean failMode) {
        this.failMode = failMode;
    }

    public boolean isFailMode() {
        return failMode;
    }

    @Override
    public boolean isAvailable() {
        return !failMode;
    }

    @Override
    public String getProviderName() {
        return "mock";
    }

    @Override
    public AiProviderResponse generateCompletion(
            AiFeature feature,
            String systemPrompt,
            String untrustedUserContent,
            Integer maxOutputTokens,
            Duration timeout
    ) throws AiUnavailableException {

        if (failMode) {
            throw new AiUnavailableException("Mock AI provider is configured in simulated failure mode.");
        }

        boolean wantsJson = systemPrompt != null && systemPrompt.toUpperCase().contains("JSON");

        String content = switch (feature) {
            case QUESTION_GENERATION -> generateQuestionsFromText(systemPrompt, untrustedUserContent);

            case MISTAKE_EXPLANATION -> wantsJson ? """
                {
                  "explanation": "You selected this option because it seems intuitive, but according to the fundamental principles of this topic, the correct option accounts for all required conditions."
                }
                """ : """
                ### Understanding Your Mistake
                You selected the incorrect option. The correct answer is based on the definition of the concept.

                **Key Concept:**
                - In this topic, the fundamental principle governs how the components interact.
                - Review the key differences between the provided options.
                """;

            case STUDY_ADVICE -> wantsJson ? generateMockStudyAdvice(untrustedUserContent) : """
                ### Personalized Study Advice
                Based on your recent assessment performance:
                1. **Focus Areas:** Dedicate more time to fundamental principles and practice questions.
                2. **Revision Plan:** Review the lecture notes and attempt 10 targeted practice questions daily.
                3. **Strengths:** Your conceptual understanding of introductory topics is strong. Keep it up!
                """;

            case EXPLANATION_GENERATION -> wantsJson ? """
                {
                  "suggestion": "The correct option is right because it accurately reflects the core definition discussed in the curriculum. The other options introduce common misconceptions that do not satisfy the required conditions."
                }
                """ : "The correct option is right because it accurately reflects the core definition discussed in the curriculum. The other options introduce common misconceptions that do not satisfy the required conditions.";

            case CHATBOT -> """
                Hello! I am your A/L Learning Platform AI Study Assistant.
                I can help clarify concepts, explain mistakes, and guide your study plan.
                How can I assist your revision today?
                """;
        };

        int inputTokens = (untrustedUserContent != null ? untrustedUserContent.length() / 4 : 20) + 50;
        int outputTokens = content.length() / 4;

        return new AiProviderResponse(content, inputTokens, outputTokens);
    }

    private String generateMockStudyAdvice(String untrustedUserContent) {
        List<String> keys = new ArrayList<>();
        if (untrustedUserContent != null) {
            Matcher m = Pattern.compile("(?i)Key:\\s*([A-Za-z0-9_:-]+)").matcher(untrustedUserContent);
            while (m.find() && keys.size() < 2) {
                keys.add("\"" + m.group(1).trim() + "\"");
            }
        }
        String keysJson = "[" + String.join(", ", keys) + "]";
        return """
            {
              "advice": "Great effort on completing your recent practice! Focus on strengthening your core understanding in the chapters where your accuracy is lower. Reviewing key definitions and attempting targeted questions will help you improve rapidly.",
              "recommendedItemKeys": %s
            }
            """.formatted(keysJson);
    }

    private String generateQuestionsFromText(String systemPrompt, String untrustedUserContent) {
        // 1. Extract raw document text from untrusted user content
        String rawText = untrustedUserContent;
        if (rawText != null) {
            Matcher tagMatcher = UNTRUSTED_TAG_PATTERN.matcher(rawText);
            if (tagMatcher.find()) {
                rawText = tagMatcher.group(1);
            }
        }
        if (rawText == null || rawText.isBlank()) {
            rawText = "Newton's laws of motion describe the relationship between a body and the forces acting upon it. The first law defines inertia and balanced forces.";
        }

        // 2. Parse options count from prompt
        int optionsCount = 4;
        if (systemPrompt != null) {
            Matcher m = OPTIONS_COUNT_PATTERN.matcher(systemPrompt);
            if (m.find()) {
                try {
                    optionsCount = Integer.parseInt(m.group(1));
                } catch (NumberFormatException ignored) {}
            }
        }

        // 3. Parse topic from prompt
        String topic = "General Topic";
        if (systemPrompt != null) {
            Matcher m = TOPIC_PATTERN.matcher(systemPrompt);
            if (m.find()) {
                String topicsLine = m.group(1);
                String[] split = topicsLine.split(",");
                if (split.length > 0 && !split[0].isBlank()) {
                    topic = split[0].trim();
                }
            }
        }

        // 4. Split document text into candidate sentences
        String[] rawSentences = rawText.split("(?<=[.!?])\\s+");
        List<String> validSentences = new ArrayList<>();
        for (String s : rawSentences) {
            String trimmed = s.trim();
            if (trimmed.length() >= 15 && trimmed.length() <= 250 && !trimmed.contains("\n")) {
                validSentences.add(trimmed);
            }
        }

        if (validSentences.isEmpty()) {
            validSentences.add(rawText.length() > 60 ? rawText.substring(0, 60).trim() : rawText.trim());
        }

        List<Map<String, Object>> questions = new ArrayList<>();
        int qNum = 1;

        for (String sentence : validSentences) {
            if (questions.size() >= 5) break;

            String subjectPhrase = sentence.length() > 50 ? sentence.substring(0, 50) + "..." : sentence;
            String qText = "According to the curriculum text, which statement is correct regarding: " + subjectPhrase;

            List<String> options = new ArrayList<>();
            // Option 0: verbatim true statement from text
            options.add(sentence);
            // Distractors
            for (int optIdx = 1; optIdx < optionsCount; optIdx++) {
                options.add("Distractor " + (char) ('A' + optIdx) + ": Alternative concept regarding " + (optIdx * 10) + "% variance");
            }

            Map<String, Object> q = new LinkedHashMap<>();
            q.put("text", qText);
            q.put("options", options);
            q.put("correctIndex", 0);
            q.put("explanation", "Option 1 is correct because the source text states: \"" + sentence + "\". The alternative options introduce inaccurate variations not supported by the section.");
            q.put("topic", topic);
            q.put("difficulty", (qNum % 2 == 0) ? "HARD" : "MEDIUM");
            q.put("excerpt", sentence);

            questions.add(q);
            qNum++;
        }

        if (rawText.contains("TRIGGER_EMPTY_EXPLANATION")) {
            Map<String, Object> emptyExpQ = new LinkedHashMap<>();
            emptyExpQ.put("text", "Question with empty explanation?");
            List<String> opts = new ArrayList<>();
            for (int i = 0; i < optionsCount; i++) opts.add("Option " + (i + 1));
            emptyExpQ.put("options", opts);
            emptyExpQ.put("correctIndex", 0);
            emptyExpQ.put("explanation", ""); // empty explanation
            emptyExpQ.put("topic", topic);
            emptyExpQ.put("difficulty", "EASY");
            emptyExpQ.put("excerpt", validSentences.get(0));
            questions.add(emptyExpQ);
        }

        if (rawText.contains("TRIGGER_OVERLENGTH_EXPLANATION")) {
            Map<String, Object> longExpQ = new LinkedHashMap<>();
            longExpQ.put("text", "Question with over-length explanation?");
            List<String> opts = new ArrayList<>();
            for (int i = 0; i < optionsCount; i++) opts.add("Option " + (i + 1));
            longExpQ.put("options", opts);
            longExpQ.put("correctIndex", 0);
            longExpQ.put("explanation", "E".repeat(1500)); // exceeds 1200 chars
            longExpQ.put("topic", topic);
            longExpQ.put("difficulty", "EASY");
            longExpQ.put("excerpt", validSentences.get(0));
            questions.add(longExpQ);
        }

        // Deterministic imperfect items for testing validation & rejected_count paths:
        if (rawText.contains("TEST_REJECTIONS") || rawText.contains("TRIGGER_INVALID_EXCERPT")) {
            Map<String, Object> badExcerptQ = new LinkedHashMap<>();
            badExcerptQ.put("text", "Which hallucinated principle is asserted here?");
            List<String> opts = new ArrayList<>();
            for (int i = 0; i < optionsCount; i++) opts.add("Option " + (i + 1));
            badExcerptQ.put("options", opts);
            badExcerptQ.put("correctIndex", 0);
            badExcerptQ.put("explanation", "Test rejected explanation");
            badExcerptQ.put("topic", topic);
            badExcerptQ.put("difficulty", "EASY");
            badExcerptQ.put("excerpt", "This imaginary excerpt sentence is definitely not present in the text.");
            questions.add(badExcerptQ);
        }

        if (rawText.contains("TRIGGER_INVALID_CORRECT_INDEX")) {
            Map<String, Object> badIndexQ = new LinkedHashMap<>();
            badIndexQ.put("text", "Question with out-of-bounds correct index?");
            List<String> opts = new ArrayList<>();
            for (int i = 0; i < optionsCount; i++) opts.add("Choice " + (i + 1));
            badIndexQ.put("options", opts);
            badIndexQ.put("correctIndex", 99); // out of bounds
            badIndexQ.put("explanation", "Test invalid index");
            badIndexQ.put("topic", topic);
            badIndexQ.put("difficulty", "MEDIUM");
            badIndexQ.put("excerpt", validSentences.get(0));
            questions.add(badIndexQ);
        }

        try {
            return objectMapper.writeValueAsString(questions);
        } catch (Exception e) {
            return "[]";
        }
    }
}
