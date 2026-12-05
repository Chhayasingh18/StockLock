package com.stocklock.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record InitializeInventoryRequest(
        @NotNull(message = "On-hand quantity is required")
        @Min(value = 0, message = "On-hand quantity cannot be negative")
        Integer onHandQuantity
) {}
