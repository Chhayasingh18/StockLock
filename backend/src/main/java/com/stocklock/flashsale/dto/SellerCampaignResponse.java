package com.stocklock.flashsale.dto;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SellerCampaignResponse(
        UUID id,
        UUID sellerId,
        String sellerName,
        UUID productId,
        String productName,
        String productSku,
        String productImageUrl,
        String name,
        String description,
        BigDecimal campaignPrice,
        int requestedQuantity,
        int allocatedTotalQuantity,
        int allocatedRemainingQuantity,
        int pendingQuantity,
        int soldQuantity,
        int releasedQuantity,
        int perCustomerLimit,
        CampaignStatus status,
        Instant startsAt,
        Instant endsAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static SellerCampaignResponse from(FlashSaleCampaign campaign) {
        return new SellerCampaignResponse(
                campaign.getId(),
                campaign.getSeller() != null ? campaign.getSeller().getId() : null,
                campaign.getSeller() != null ? campaign.getSeller().getFullName() : null,
                campaign.getProduct() != null ? campaign.getProduct().getId() : null,
                campaign.getProduct() != null ? campaign.getProduct().getName() : null,
                campaign.getProduct() != null ? campaign.getProduct().getSku() : null,
                campaign.getProduct() != null ? campaign.getProduct().getImageUrl() : null,
                campaign.getName(),
                campaign.getDescription(),
                campaign.getCampaignPrice(),
                campaign.getRequestedQuantity(),
                campaign.getAllocatedTotalQuantity(),
                campaign.getAllocatedRemainingQuantity(),
                campaign.getPendingQuantity(),
                campaign.getSoldQuantity(),
                campaign.getReleasedQuantity(),
                campaign.getPerCustomerLimit(),
                campaign.getStatus(),
                campaign.getStartsAt(),
                campaign.getEndsAt(),
                campaign.getCreatedAt(),
                campaign.getUpdatedAt()
        );
    }
}
