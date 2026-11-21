package com.allearning.backend.commerce.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for PATCH /api/admin/orders/{id}/fulfillment-status.
 * courierName and trackingNumber are only accepted when moving to SHIPPED.
 * trackingNote is kept for backwards compatibility (combined display text).
 */
public record FulfillmentUpdateRequest(
        @NotBlank
        String status,
        @Size(max = 500)
        String trackingNote,
        @Size(max = 100)
        String courierName,
        @Size(max = 100)
        String trackingNumber
) {
    public FulfillmentUpdateRequest(String status, String trackingNote) {
        this(status, trackingNote, null, null);
    }

    @JsonProperty("trackingNote")
    public String getTrackingNoteCamel() { return trackingNote; }
    @JsonProperty("courierName")
    public String getCourierNameCamel() { return courierName; }
    @JsonProperty("trackingNumber")
    public String getTrackingNumberCamel() { return trackingNumber; }
}

