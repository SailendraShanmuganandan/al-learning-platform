package com.allearning.backend.learning.dto;

import java.util.List;

public record BulkApproveResponse(
        List<Long> approved,
        List<SkippedItem> skipped
) {
    public record SkippedItem(Long id, String reason) {}
}
