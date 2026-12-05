package com.stocklock.flashsale.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CreateCampaignRequest(
        @NotNull(message = "Product ID is required")
        UUID productId,

        @NotBlank(message = "Campaign name is required")
        @Size(max = 200, message = "Campaign name must not exceed 200 characters")
        String name,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        @NotNull(message = "Campaign price is required")
        @DecimalMin(value = "0.00", message = "Campaign price must be non-negative")
        @Digits(integer = 10, fraction = 2, message = "Price format must not exceed 10 integer digits and 2 decimal places")
        BigDecimal campaignPrice,

        @NotNull(message = "Requested quantity is required")
        @Min(value = 1, message = "Requested quantity must be at least 1")
        Integer requestedQuantity,

        @NotNull(message = "Per-customer limit is required")
        @Min(value = 1, message = "Per-customer limit must be at least 1")
        Integer perCustomerLimit,

        @NotBlank(message = "Idempotency key is required")
        @Size(max = 64, message = "Idempotency key must not exceed 64 characters")
        String idempotencyKey,

        @NotNull(message = "Start time is required")
        Instant startsAt,

        @NotNull(message = "End time is required")
        Instant endsAt
) {}
