package com.stocklock.flashsale.dto;

import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;

import java.time.Instant;
import java.util.UUID;

public record ReservationResponse(
        UUID id,
        UUID campaignId,
        String campaignName,
        UUID customerId,
        int quantity,
        ReservationStatus status,
        Instant expiresAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static ReservationResponse from(FlashSaleReservation reservation) {
        return new ReservationResponse(
                reservation.getId(),
                reservation.getCampaign() != null ? reservation.getCampaign().getId() : null,
                reservation.getCampaign() != null ? reservation.getCampaign().getName() : null,
                reservation.getCustomer() != null ? reservation.getCustomer().getId() : null,
                reservation.getQuantity(),
                reservation.getStatus(),
                reservation.getExpiresAt(),
                reservation.getCreatedAt(),
                reservation.getUpdatedAt()
        );
    }
}
