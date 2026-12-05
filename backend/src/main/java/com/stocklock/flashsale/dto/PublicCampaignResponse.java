package com.stocklock.flashsale.dto;

import com.stocklock.flashsale.entity.FlashSaleCampaign;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PublicCampaignResponse(
        UUID id,
        UUID productId,
        String productName,
        String productDescription,
        String productImageUrl,
        String name,
        String description,
        BigDecimal campaignPrice,
        int availableQuantity,
        int perCustomerLimit,
        Instant startsAt,
        Instant endsAt
) {
    public static PublicCampaignResponse from(FlashSaleCampaign campaign) {
        int available = Math.max(0, campaign.getAllocatedRemainingQuantity() - campaign.getPendingQuantity());
        return new PublicCampaignResponse(
                campaign.getId(),
                campaign.getProduct() != null ? campaign.getProduct().getId() : null,
                campaign.getProduct() != null ? campaign.getProduct().getName() : null,
                campaign.getProduct() != null ? campaign.getProduct().getDescription() : null,
                campaign.getProduct() != null ? campaign.getProduct().getImageUrl() : null,
                campaign.getName(),
                campaign.getDescription(),
                campaign.getCampaignPrice(),
                available,
                campaign.getPerCustomerLimit(),
                campaign.getStartsAt(),
                campaign.getEndsAt()
        );
    }
}
