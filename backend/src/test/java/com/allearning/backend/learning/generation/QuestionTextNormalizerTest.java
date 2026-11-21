package com.allearning.backend.learning.generation;

import com.allearning.backend.learning.generation.validator.QuestionTextNormalizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuestionTextNormalizerTest {

    @Test
    @DisplayName("NFKC normalizes fullwidth compatibility characters and collapses whitespace")
    void testNfkcAndWhitespaceCollapsing() {
        // Fullwidth digits and letters: "１２３　ＡＢＣ"
        String fullWidth = "１２３\t\t\n  ＡＢＣ  ";
        String normalized = QuestionTextNormalizer.normalize(fullWidth);
        // NFKC converts fullwidth chars to ASCII; whitespace is collapsed
        assertTrue(normalized.contains("123"));
        assertTrue(normalized.contains("abc"));

        // Decomposed e + combining acute -> é
        String decomposed = "re\u0301sume\u0301";
        String normalizedResume = QuestionTextNormalizer.normalize(decomposed);
        assertTrue(normalizedResume.contains("résumé") || normalizedResume.contains("resume"));
        // Whitespace is collapsed to single space
        assertEquals("hello world", QuestionTextNormalizer.normalize("hello   \t  world"));
    }

    @Test
    @DisplayName("Normalize returns empty string for null input")
    void testNormalizeNull() {
        assertEquals("", QuestionTextNormalizer.normalize(null));
    }

    @Test
    @DisplayName("Normalize lowercases text")
    void testNormalizeLowercase() {
        assertEquals("hypertext transfer protocol http", QuestionTextNormalizer.normalize("HYPERTEXT TRANSFER PROTOCOL HTTP"));
    }

    @Test
    @DisplayName("Sinhala and Tamil text is preserved and whitespace collapsed")
    void testSinhalaAndTamilPreservation() {
        String sinhala = "පරිගණක  ජාලකරණය   සහ  ප්‍රොටෝකෝල";
        String normalizedSinhala = QuestionTextNormalizer.normalize(sinhala);
        // Multiple spaces collapsed to one
        assertFalse(normalizedSinhala.contains("  "));
        assertTrue(normalizedSinhala.contains("ජාලකරණය"));

        String tamil = "கணினி  வலையமைப்பு   மற்றும்  விதிகள்";
        String normalizedTamil = QuestionTextNormalizer.normalize(tamil);
        assertFalse(normalizedTamil.contains("  "));
        assertTrue(normalizedTamil.contains("வலையமைப்பு"));
    }

    @Test
    @DisplayName("Detects visual references in English text")
    void testVisualKeywordDetectionEnglish() {
        assertTrue(QuestionTextNormalizer.containsVisualReference("As shown in the figure, which protocol is used?"));
        assertTrue(QuestionTextNormalizer.containsVisualReference("Refer to the diagram above to find IP class."));
        assertTrue(QuestionTextNormalizer.containsVisualReference("What does row 3 in the table below represent?"));
        assertTrue(QuestionTextNormalizer.containsVisualReference("See the graph for details"));
        assertTrue(QuestionTextNormalizer.containsVisualReference("Based on the illustration below"));
    }

    @Test
    @DisplayName("Detects visual references in Sinhala text")
    void testVisualKeywordDetectionSinhala() {
        assertTrue(QuestionTextNormalizer.containsVisualReference("ඉහත රූපයේ දැක්වෙන පරිපථය කුමක්ද?"));
        assertTrue(QuestionTextNormalizer.containsVisualReference("පහත සටහන බලන්න"));
        assertTrue(QuestionTextNormalizer.containsVisualReference("පහත වගුව අධ්‍යයනය කර"));
        assertTrue(QuestionTextNormalizer.containsVisualReference("ප්‍රස්තාරය අනුව උපරිම අගය"));
    }

    @Test
    @DisplayName("Detects visual references in Tamil text")
    void testVisualKeywordDetectionTamil() {
        // "மேலே" keyword — above
        assertTrue(QuestionTextNormalizer.containsVisualReference("மேலே உள்ள வரைபடத்தைப் பார்க்கவும்"));
        // "கீழே" keyword — below
        assertTrue(QuestionTextNormalizer.containsVisualReference("கீழே உள்ள தரவை கவனமாக படிக்கவும்"));
        // "அட்டவணை" keyword — table (substring of அட்டவணையில்)
        assertTrue(QuestionTextNormalizer.containsVisualReference("அட்டவணையில் கொடுக்கப்பட்டுள்ள தரவை பார்க்கவும்"));
        // "படம்" keyword verbatim — image/picture
        assertTrue(QuestionTextNormalizer.containsVisualReference("படம் மூலம் விளக்கப்படும் கருத்து யாது?"));
    }

    @Test
    @DisplayName("Does not falsely detect visual keywords in normal questions")
    void testNoFalsePositiveVisualKeywords() {
        assertFalse(QuestionTextNormalizer.containsVisualReference("Which protocol operates at the Transport Layer?"));
        assertFalse(QuestionTextNormalizer.containsVisualReference("What is the subnet mask for a /24 prefix?"));
        assertFalse(QuestionTextNormalizer.containsVisualReference(null));
        assertFalse(QuestionTextNormalizer.containsVisualReference("   "));
    }

    @Test
    @DisplayName("Verifies excerpt existence in pre-normalized document text")
    void testExcerptVerification() {
        String source = "The Transmission Control Protocol (TCP) is a connection-oriented, reliable transport protocol. " +
                "It uses a three-way handshake (SYN, SYN-ACK, ACK) to establish a connection before data transmission.";
        String normalizedSource = QuestionTextNormalizer.normalize(source);

        // Exact match (after normalization)
        assertTrue(QuestionTextNormalizer.isExcerptInDocument(
                "Transmission Control Protocol (TCP) is a connection-oriented", normalizedSource));

        // Extra whitespace in excerpt — normalize handles it
        assertTrue(QuestionTextNormalizer.isExcerptInDocument(
                "three-way   handshake  (SYN, SYN-ACK, ACK)", normalizedSource));

        // Non-existent excerpt
        assertFalse(QuestionTextNormalizer.isExcerptInDocument(
                "UDP is a connectionless unreliable protocol", normalizedSource));

        // Null and blank handling
        assertFalse(QuestionTextNormalizer.isExcerptInDocument(null, normalizedSource));
        assertFalse(QuestionTextNormalizer.isExcerptInDocument("   ", normalizedSource));
        assertFalse(QuestionTextNormalizer.isExcerptInDocument("TCP", null));
    }
}
