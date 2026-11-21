package com.allearning.backend.learning.generation.validator;

import java.text.Normalizer;
import java.util.List;
import java.util.regex.Pattern;

public final class QuestionTextNormalizer {

    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("[\\s\\p{Z}]+");

    // Case-insensitive visual/diagram reference keywords (English, Sinhala, Tamil)
    private static final List<String> VISUAL_KEYWORDS = List.of(
            // English
            "figure", "diagram", "image", "picture", "chart", "graph", "table",
            "shown above", "shown below", "as shown in", "refer to the image",
            "refer to the picture", "refer to the diagram", "illustration", "plot",
            // Sinhala
            "රූපය", "සටහන", "ප්‍රස්තාරය", "වගුව", "ඉහත", "පහත",
            // Tamil
            "படம்", "வரைபடம்", "அட்டவணை", "மேலே", "கீழே"
    );

    private QuestionTextNormalizer() {}

    /**
     * Normalizes text using Unicode NFKC normalization, collapsing all whitespace
     * to single ASCII spaces, trimming, and converting to lowercase for robust comparisons.
     */
    public static String normalize(String text) {
        if (text == null) return "";
        String nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC);
        String collapsed = WHITESPACE_PATTERN.matcher(nfkc).replaceAll(" ");
        return collapsed.trim().toLowerCase();
    }

    /**
     * Checks if the text references an image, diagram, figure, chart, table, or visual artifact.
     */
    public static boolean containsVisualReference(String text) {
        if (text == null || text.isBlank()) return false;
        String normalized = normalize(text);
        for (String keyword : VISUAL_KEYWORDS) {
            String normalizedKeyword = normalize(keyword);
            if (normalized.contains(normalizedKeyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Verifies that the excerpt appears in the document text verbatim after
     * Unicode NFKC and whitespace/case normalization.
     */
    public static boolean isExcerptInDocument(String excerpt, String normalizedDocumentText) {
        if (excerpt == null || excerpt.isBlank() || normalizedDocumentText == null) {
            return false;
        }
        String normalizedExcerpt = normalize(excerpt);
        if (normalizedExcerpt.length() < 5) {
            return false;
        }
        return normalizedDocumentText.contains(normalizedExcerpt);
    }
}
