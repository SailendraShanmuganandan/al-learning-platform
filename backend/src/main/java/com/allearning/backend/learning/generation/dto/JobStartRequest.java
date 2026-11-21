package com.allearning.backend.learning.generation.dto;

public record JobStartRequest(
        Long documentId,
        Integer questionCount,
        String language
) {}
