package com.stocklock.flashsale.entity;

import com.stocklock.user.entity.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "flash_sale_customer_counters")
public class FlashSaleCustomerCounter {

    @EmbeddedId
    private FlashSaleCustomerCounterId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("campaignId")
    @JoinColumn(name = "campaign_id", nullable = false)
    private FlashSaleCampaign campaign;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("customerId")
    @JoinColumn(name = "customer_id", nullable = false)
    private UserAccount customer;

    @Column(name = "reserved_quantity", nullable = false)
    private int reservedQuantity;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected FlashSaleCustomerCounter() {
        // Required by JPA specification
    }

    public FlashSaleCustomerCounter(FlashSaleCampaign campaign, UserAccount customer, int reservedQuantity) {
        this.campaign = campaign;
        this.customer = customer;
        if (campaign != null && customer != null) {
            this.id = new FlashSaleCustomerCounterId(campaign.getId(), customer.getId());
        }
        this.reservedQuantity = reservedQuantity;
    }

    @PrePersist
    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
        if (this.id == null && this.campaign != null && this.customer != null) {
            this.id = new FlashSaleCustomerCounterId(this.campaign.getId(), this.customer.getId());
        }
    }

    public FlashSaleCustomerCounterId getId() {
        return id;
    }

    public void setId(FlashSaleCustomerCounterId id) {
        this.id = id;
    }

    public FlashSaleCampaign getCampaign() {
        return campaign;
    }

    public void setCampaign(FlashSaleCampaign campaign) {
        this.campaign = campaign;
        if (this.id != null && campaign != null) {
            this.id.setCampaignId(campaign.getId());
        }
    }

    public UserAccount getCustomer() {
        return customer;
    }

    public void setCustomer(UserAccount customer) {
        this.customer = customer;
        if (this.id != null && customer != null) {
            this.id.setCustomerId(customer.getId());
        }
    }

    public int getReservedQuantity() {
        return reservedQuantity;
    }

    public void setReservedQuantity(int reservedQuantity) {
        this.reservedQuantity = reservedQuantity;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FlashSaleCustomerCounter that = (FlashSaleCustomerCounter) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "FlashSaleCustomerCounter{" +
                "id=" + id +
                ", reservedQuantity=" + reservedQuantity +
                ", updatedAt=" + updatedAt +
                '}';
    }
}
