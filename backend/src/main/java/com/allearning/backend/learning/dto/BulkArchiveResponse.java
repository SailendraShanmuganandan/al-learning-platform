package com.allearning.backend.learning.dto;

import java.util.List;

public record BulkArchiveResponse(
        List<Long> archived,
        List<SkippedItem> skipped
) {
    public record SkippedItem(Long id, String reason) {}
}
