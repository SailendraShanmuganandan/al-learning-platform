package com.allearning.backend.learning.generation.service;

import java.util.ArrayList;
import java.util.List;

public final class DocumentSectionSplitter {

    private DocumentSectionSplitter() {}

    /**
     * Splits document text into evenly distributed sections on natural boundaries
     * (paragraph breaks, newlines, or sentence boundaries).
     *
     * @param fullText document text
     * @param targetChars target characters per section (e.g. 6000)
     * @param maxSections maximum sections to create (e.g. 12)
     * @return list of section texts
     */
    public static List<String> split(String fullText, int targetChars, int maxSections) {
        if (fullText == null || fullText.isBlank()) {
            return List.of();
        }

        String trimmed = fullText.trim();
        int totalLen = trimmed.length();

        if (totalLen <= targetChars || maxSections <= 1) {
            return List.of(trimmed);
        }

        int desiredCount = (int) Math.ceil((double) totalLen / targetChars);
        int numSections = Math.min(maxSections, Math.max(1, desiredCount));

        if (numSections == 1) {
            return List.of(trimmed);
        }

        int avgSlice = totalLen / numSections;
        List<String> sections = new ArrayList<>(numSections);
        int startIndex = 0;

        for (int i = 0; i < numSections; i++) {
            if (startIndex >= totalLen) break;

            if (i == numSections - 1) {
                String lastSection = trimmed.substring(startIndex).trim();
                if (!lastSection.isEmpty()) sections.add(lastSection);
                break;
            }

            int idealEnd = Math.min(totalLen, startIndex + avgSlice);
            int breakIndex = findNaturalBreak(trimmed, idealEnd, Math.min(400, avgSlice / 2));

            String section = trimmed.substring(startIndex, breakIndex).trim();
            if (!section.isEmpty()) {
                sections.add(section);
            }
            startIndex = breakIndex;
        }

        return sections.isEmpty() ? List.of(trimmed) : sections;
    }

    private static int findNaturalBreak(String text, int idealIndex, int searchWindow) {
        int min = Math.max(0, idealIndex - searchWindow);
        int max = Math.min(text.length(), idealIndex + searchWindow);

        // 1. Try double newline (paragraph boundary)
        int idx = text.indexOf("\n\n", idealIndex);
        if (idx != -1 && idx <= max) {
            return idx + 2;
        }
        idx = text.lastIndexOf("\n\n", idealIndex);
        if (idx != -1 && idx >= min) {
            return idx + 2;
        }

        // 2. Try single newline
        idx = text.indexOf('\n', idealIndex);
        if (idx != -1 && idx <= max) {
            return idx + 1;
        }
        idx = text.lastIndexOf('\n', idealIndex);
        if (idx != -1 && idx >= min) {
            return idx + 1;
        }

        // 3. Try sentence end
        idx = text.indexOf(". ", idealIndex);
        if (idx != -1 && idx <= max) {
            return idx + 2;
        }
        idx = text.lastIndexOf(". ", idealIndex);
        if (idx != -1 && idx >= min) {
            return idx + 2;
        }

        return idealIndex;
    }
}
