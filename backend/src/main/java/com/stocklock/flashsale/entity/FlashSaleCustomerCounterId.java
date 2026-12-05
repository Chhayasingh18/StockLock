package com.stocklock.flashsale.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class FlashSaleCustomerCounterId implements Serializable {

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    public FlashSaleCustomerCounterId() {
        // Required by JPA
    }

    public FlashSaleCustomerCounterId(UUID campaignId, UUID customerId) {
        this.campaignId = campaignId;
        this.customerId = customerId;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public void setCampaignId(UUID campaignId) {
        this.campaignId = campaignId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public void setCustomerId(UUID customerId) {
        this.customerId = customerId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FlashSaleCustomerCounterId that = (FlashSaleCustomerCounterId) o;
        return Objects.equals(campaignId, that.campaignId) &&
               Objects.equals(customerId, that.customerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(campaignId, customerId);
    }

    @Override
    public String toString() {
        return "FlashSaleCustomerCounterId{" +
               "campaignId=" + campaignId +
               ", customerId=" + customerId +
               '}';
    }
}
