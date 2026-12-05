package com.stocklock.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdjustInventoryRequest(
        @NotNull(message = "Adjustment quantity is required")
        Integer adjustmentQuantity,

        @NotBlank(message = "Adjustment reason is required")
        @Size(max = 255, message = "Adjustment reason must not exceed 255 characters")
        String reason
) {}
