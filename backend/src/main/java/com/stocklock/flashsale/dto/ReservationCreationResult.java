package com.stocklock.flashsale.dto;

public record ReservationCreationResult(
        ReservationResponse reservation,
        boolean newlyCreated
) {}
