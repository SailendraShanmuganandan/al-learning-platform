package com.allearning.backend.learning.dto;

public record MistakeExplanationResponse(
        String explanation,
        boolean cached,
        SimpleTopicInfo topic,
        SimpleChapterInfo chapter,
        boolean aiGenerated
) {
    public record SimpleTopicInfo(Long id, String name) {}
    public record SimpleChapterInfo(Long id, String name) {}
}
