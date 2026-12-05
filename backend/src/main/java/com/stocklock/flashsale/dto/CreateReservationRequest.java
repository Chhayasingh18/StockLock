package com.stocklock.flashsale.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateReservationRequest(
        @NotNull(message = "Campaign ID is required")
        UUID campaignId,

        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity,

        @NotBlank(message = "Idempotency key is required")
        @Size(max = 64, message = "Idempotency key must not exceed 64 characters")
        String idempotencyKey
) {}
