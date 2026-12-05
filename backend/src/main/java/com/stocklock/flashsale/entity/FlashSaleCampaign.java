package com.stocklock.flashsale.entity;

import com.stocklock.product.entity.Product;
import com.stocklock.user.entity.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "flash_sale_campaigns")
public class FlashSaleCampaign {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private UserAccount seller;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "campaign_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal campaignPrice;

    @Column(name = "requested_quantity", nullable = false)
    private int requestedQuantity;

    @Column(name = "allocated_total_quantity", nullable = false)
    private int allocatedTotalQuantity;

    @Column(name = "allocated_remaining_quantity", nullable = false)
    private int allocatedRemainingQuantity;

    @Column(name = "pending_quantity", nullable = false)
    private int pendingQuantity;

    @Column(name = "sold_quantity", nullable = false)
    private int soldQuantity;

    @Column(name = "released_quantity", nullable = false)
    private int releasedQuantity;

    @Column(name = "per_customer_limit", nullable = false)
    private int perCustomerLimit;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CampaignStatus status;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected FlashSaleCampaign() {
        // Required by JPA specification
    }

    public FlashSaleCampaign(UserAccount seller, Product product, String name, String description,
                             BigDecimal campaignPrice, int requestedQuantity, int perCustomerLimit,
                             String idempotencyKey, Instant startsAt, Instant endsAt) {
        this.seller = seller;
        this.product = product;
        this.name = name;
        this.description = description;
        this.campaignPrice = campaignPrice;
        this.requestedQuantity = requestedQuantity;
        this.allocatedTotalQuantity = 0;
        this.allocatedRemainingQuantity = 0;
        this.pendingQuantity = 0;
        this.soldQuantity = 0;
        this.releasedQuantity = 0;
        this.perCustomerLimit = perCustomerLimit;
        this.status = CampaignStatus.DRAFT;
        this.idempotencyKey = idempotencyKey;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
        if (this.status == null) {
            this.status = CampaignStatus.DRAFT;
        }
        if (this.perCustomerLimit <= 0) {
            this.perCustomerLimit = 1;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UserAccount getSeller() {
        return seller;
    }

    public void setSeller(UserAccount seller) {
        this.seller = seller;
    }

    public Product getProduct() {
        return product;
    }

    public void setProduct(Product product) {
        this.product = product;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getCampaignPrice() {
        return campaignPrice;
    }

    public void setCampaignPrice(BigDecimal campaignPrice) {
        this.campaignPrice = campaignPrice;
    }

    public int getRequestedQuantity() {
        return requestedQuantity;
    }

    public void setRequestedQuantity(int requestedQuantity) {
        this.requestedQuantity = requestedQuantity;
    }

    public int getAllocatedTotalQuantity() {
        return allocatedTotalQuantity;
    }

    public void setAllocatedTotalQuantity(int allocatedTotalQuantity) {
        this.allocatedTotalQuantity = allocatedTotalQuantity;
    }

    public int getAllocatedRemainingQuantity() {
        return allocatedRemainingQuantity;
    }

    public void setAllocatedRemainingQuantity(int allocatedRemainingQuantity) {
        this.allocatedRemainingQuantity = allocatedRemainingQuantity;
    }

    public int getPendingQuantity() {
        return pendingQuantity;
    }

    public void setPendingQuantity(int pendingQuantity) {
        this.pendingQuantity = pendingQuantity;
    }

    public int getSoldQuantity() {
        return soldQuantity;
    }

    public void setSoldQuantity(int soldQuantity) {
        this.soldQuantity = soldQuantity;
    }

    public int getReleasedQuantity() {
        return releasedQuantity;
    }

    public void setReleasedQuantity(int releasedQuantity) {
        this.releasedQuantity = releasedQuantity;
    }

    public int getPerCustomerLimit() {
        return perCustomerLimit;
    }

    public void setPerCustomerLimit(int perCustomerLimit) {
        this.perCustomerLimit = perCustomerLimit;
    }

    public CampaignStatus getStatus() {
        return status;
    }

    public void setStatus(CampaignStatus status) {
        this.status = status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public void setStartsAt(Instant startsAt) {
        this.startsAt = startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public void setEndsAt(Instant endsAt) {
        this.endsAt = endsAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FlashSaleCampaign that = (FlashSaleCampaign) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "FlashSaleCampaign{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", campaignPrice=" + campaignPrice +
                ", requestedQuantity=" + requestedQuantity +
                ", status=" + status +
                '}';
    }
}
