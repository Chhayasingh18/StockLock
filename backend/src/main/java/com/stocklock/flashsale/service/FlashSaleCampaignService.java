package com.stocklock.flashsale.service;

import com.stocklock.flashsale.dto.CreateCampaignRequest;
import com.stocklock.flashsale.dto.PublicCampaignResponse;
import com.stocklock.flashsale.dto.SellerCampaignResponse;
import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounter;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.exception.CampaignNotFoundException;
import com.stocklock.flashsale.exception.DuplicateCampaignException;
import com.stocklock.flashsale.exception.IllegalCampaignAllocationException;
import com.stocklock.flashsale.exception.InvalidCampaignStateException;
import com.stocklock.flashsale.exception.InvalidCampaignTimeWindowException;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.exception.InsufficientInventoryException;
import com.stocklock.inventory.exception.InventoryNotFoundException;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.product.dto.PagedResponse;
import com.stocklock.product.entity.Product;
import com.stocklock.product.exception.ProductNotFoundException;
import com.stocklock.product.repository.ProductRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class FlashSaleCampaignService {

    private final FlashSaleCampaignRepository campaignRepository;
    private final InventoryRepository inventoryRepository;
    private final ProductRepository productRepository;
    private final FlashSaleReservationRepository reservationRepository;
    private final FlashSaleCustomerCounterRepository customerCounterRepository;

    public FlashSaleCampaignService(FlashSaleCampaignRepository campaignRepository,
                                    InventoryRepository inventoryRepository,
                                    ProductRepository productRepository,
                                    FlashSaleReservationRepository reservationRepository,
                                    FlashSaleCustomerCounterRepository customerCounterRepository) {
        this.campaignRepository = campaignRepository;
        this.inventoryRepository = inventoryRepository;
        this.productRepository = productRepository;
        this.reservationRepository = reservationRepository;
        this.customerCounterRepository = customerCounterRepository;
    }

    // =========================================================================
    // CAMPAIGN CREATION
    // =========================================================================

    @Transactional
    public FlashSaleCampaign createCampaign(
            UUID sellerId,
            UUID productId,
            String name,
            String description,
            BigDecimal campaignPrice,
            int requestedQuantity,
            int perCustomerLimit,
            String idempotencyKey,
            Instant startsAt,
            Instant endsAt
    ) {
        validateCreationParameters(sellerId, productId, name, campaignPrice, requestedQuantity,
                perCustomerLimit, idempotencyKey, startsAt, endsAt);

        Product product = findAndVerifySellerOwnership(sellerId, productId);

        if (!product.isActive()) {
            throw new IllegalStateException("Cannot create a flash-sale campaign for an inactive product");
        }

        if (!inventoryRepository.existsByProductId(productId)) {
            throw new InventoryNotFoundException("Inventory not initialized for product: " + productId);
        }

        if (campaignRepository.existsBySellerIdAndIdempotencyKey(sellerId, idempotencyKey)) {
            throw new DuplicateCampaignException("Campaign with idempotency key already exists for this seller: " + idempotencyKey);
        }

        FlashSaleCampaign campaign = new FlashSaleCampaign(
                product.getSeller(),
                product,
                name.trim(),
                description,
                campaignPrice,
                requestedQuantity,
                perCustomerLimit,
                idempotencyKey,
                startsAt,
                endsAt
        );

        try {
            return campaignRepository.saveAndFlush(campaign);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateCampaignException("Campaign with idempotency key already exists for this seller: " + idempotencyKey);
        }
    }

    // =========================================================================
    // CAMPAIGN SCHEDULING (DRAFT -> SCHEDULED)
    // =========================================================================

    @Transactional
    public FlashSaleCampaign scheduleCampaign(UUID sellerId, UUID campaignId) {
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException("Campaign not found with id: " + campaignId));

        if (sellerId != null && !campaign.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to manage this campaign");
        }

        if (campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new InvalidCampaignStateException("Cannot schedule campaign in status: " + campaign.getStatus());
        }

        if (!campaign.getEndsAt().isAfter(Instant.now())) {
            throw new InvalidCampaignTimeWindowException("Cannot schedule campaign whose end time has already passed");
        }

        if (!campaign.getProduct().isActive()) {
            throw new IllegalStateException("Cannot schedule campaign for an inactive product");
        }

        campaign.setStatus(CampaignStatus.SCHEDULED);
        return campaignRepository.saveAndFlush(campaign);
    }

    // =========================================================================
    // CAMPAIGN ACTIVATION & INVENTORY ALLOCATION (SCHEDULED/DRAFT -> ACTIVE)
    // =========================================================================

    @Transactional
    public FlashSaleCampaign activateCampaign(UUID campaignId) {
        return activateCampaign(null, campaignId);
    }

    @Transactional
    public FlashSaleCampaign activateCampaign(UUID sellerId, UUID campaignId) {
        // Step 1: Acquire PESSIMISTIC_WRITE lock on Campaign (first in lock hierarchy)
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException("Campaign not found with id: " + campaignId));

        if (sellerId != null && !campaign.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to activate this campaign");
        }

        // Step 2: Validate campaign lifecycle state
        if (campaign.getStatus() == CampaignStatus.ACTIVE) {
            throw new InvalidCampaignStateException("Campaign is already ACTIVE");
        }

        if (campaign.getStatus() != CampaignStatus.SCHEDULED && campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new InvalidCampaignStateException("Cannot activate campaign in status: " + campaign.getStatus());
        }

        Instant now = Instant.now();
        if (!campaign.getEndsAt().isAfter(now)) {
            throw new InvalidCampaignTimeWindowException("Cannot activate campaign whose end time has already passed");
        }

        Product product = campaign.getProduct();
        if (!product.isActive()) {
            throw new IllegalStateException("Cannot activate campaign for an inactive product");
        }

        if (campaign.getAllocatedTotalQuantity() != 0) {
            throw new InvalidCampaignStateException("Campaign has already allocated inventory");
        }

        int requested = campaign.getRequestedQuantity();
        if (requested <= 0) {
            throw new IllegalCampaignAllocationException("Requested allocation quantity must be greater than zero");
        }

        // Step 3: Acquire PESSIMISTIC_WRITE lock on Inventory (second in lock hierarchy)
        Inventory inventory = inventoryRepository.findByProductIdWithPessimisticLock(product.getId())
                .orElseThrow(() -> new InventoryNotFoundException("Inventory not found for product: " + product.getId()));

        // Step 4: Verify available inventory (available = on_hand - reserved)
        int available = inventory.getOnHandQuantity() - inventory.getReservedQuantity();
        if (available < requested) {
            throw new InsufficientInventoryException(
                    String.format("Insufficient available inventory for product %s. Available: %d, Requested: %d",
                            product.getId(), available, requested)
            );
        }

        // Step 5: Atomically update inventory and campaign allocation
        inventory.setReservedQuantity(inventory.getReservedQuantity() + requested);

        campaign.setAllocatedTotalQuantity(requested);
        campaign.setAllocatedRemainingQuantity(requested);
        campaign.setPendingQuantity(0);
        campaign.setSoldQuantity(0);
        campaign.setReleasedQuantity(0);
        campaign.setStatus(CampaignStatus.ACTIVE);

        // Step 6: Flush changes transactionally
        inventoryRepository.saveAndFlush(inventory);
        return campaignRepository.saveAndFlush(campaign);
    }

    // =========================================================================
    // CAMPAIGN CANCELLATION (DRAFT/SCHEDULED/ACTIVE -> CANCELLED)
    // =========================================================================

    @Transactional
    public FlashSaleCampaign cancelCampaign(UUID sellerId, UUID campaignId) {
        // Step 1: Lock Campaign
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException("Campaign not found with id: " + campaignId));

        if (sellerId != null && !campaign.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to cancel this campaign");
        }

        if (campaign.getStatus() == CampaignStatus.CANCELLED || campaign.getStatus() == CampaignStatus.ENDED) {
            throw new InvalidCampaignStateException("Cannot cancel campaign in status: " + campaign.getStatus());
        }

        // Step 1b: Cancel all PENDING reservations before transitioning campaign status.
        // This prevents orphaned reservations and maintains the V3 invariant:
        //   pending_quantity <= allocated_remaining_quantity
        // Lock order: campaign (already held) → reservation → customer-counter (consistent with
        // confirmReservation, cancelReservation, and expireReservation).
        if (campaign.getStatus() == CampaignStatus.ACTIVE) {
            cancelPendingReservationsForCampaign(campaign);
        }

        // Step 2: If ACTIVE and holds unconsumed allocation, release it back to general inventory
        if (campaign.getStatus() == CampaignStatus.ACTIVE && campaign.getAllocatedRemainingQuantity() > 0) {
            Inventory inventory = inventoryRepository.findByProductIdWithPessimisticLock(campaign.getProduct().getId())
                    .orElseThrow(() -> new InventoryNotFoundException("Inventory not found for product: " + campaign.getProduct().getId()));

            int unconsumed = campaign.getAllocatedRemainingQuantity();
            inventory.setReservedQuantity(inventory.getReservedQuantity() - unconsumed);

            campaign.setReleasedQuantity(campaign.getReleasedQuantity() + unconsumed);
            campaign.setAllocatedRemainingQuantity(0);

            inventoryRepository.saveAndFlush(inventory);
        }

        campaign.setStatus(CampaignStatus.CANCELLED);
        return campaignRepository.saveAndFlush(campaign);
    }

    // =========================================================================
    // CAMPAIGN TERMINATION (ACTIVE -> ENDED)
    // =========================================================================

    @Transactional
    public FlashSaleCampaign endCampaign(UUID campaignId) {
        return endCampaign(null, campaignId);
    }

    @Transactional
    public FlashSaleCampaign endCampaign(UUID sellerId, UUID campaignId) {
        // Step 1: Lock Campaign
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException("Campaign not found with id: " + campaignId));

        if (sellerId != null && !campaign.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to manage this campaign");
        }

        if (campaign.getStatus() != CampaignStatus.ACTIVE) {
            throw new InvalidCampaignStateException("Only ACTIVE campaigns can be ended, current status: " + campaign.getStatus());
        }

        // Step 1b: Cancel all PENDING reservations before ending the campaign.
        // Consistent lock order: campaign (held) → reservation → counter.
        cancelPendingReservationsForCampaign(campaign);

        // Step 2: Release any remaining unconsumed allocation
        if (campaign.getAllocatedRemainingQuantity() > 0) {
            Inventory inventory = inventoryRepository.findByProductIdWithPessimisticLock(campaign.getProduct().getId())
                    .orElseThrow(() -> new InventoryNotFoundException("Inventory not found for product: " + campaign.getProduct().getId()));

            int unconsumed = campaign.getAllocatedRemainingQuantity();
            inventory.setReservedQuantity(inventory.getReservedQuantity() - unconsumed);

            campaign.setReleasedQuantity(campaign.getReleasedQuantity() + unconsumed);
            campaign.setAllocatedRemainingQuantity(0);

            inventoryRepository.saveAndFlush(inventory);
        }

        campaign.setStatus(CampaignStatus.ENDED);
        return campaignRepository.saveAndFlush(campaign);
    }

    // =========================================================================
    // READ-ONLY QUERIES
    // =========================================================================

    @Transactional(readOnly = true)
    public FlashSaleCampaign getCampaign(UUID campaignId) {
        return campaignRepository.findById(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException("Campaign not found with id: " + campaignId));
    }

    @Transactional(readOnly = true)
    public FlashSaleCampaign getSellerCampaign(UUID sellerId, UUID campaignId) {
        FlashSaleCampaign campaign = getCampaign(campaignId);
        if (!campaign.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to view this campaign");
        }
        return campaign;
    }

    @Transactional(readOnly = true)
    public List<FlashSaleCampaign> getSellerCampaigns(UUID sellerId) {
        return campaignRepository.findBySellerId(sellerId);
    }

    @Transactional(readOnly = true)
    public PagedResponse<SellerCampaignResponse> getSellerCampaigns(UUID sellerId, Pageable pageable) {
        Objects.requireNonNull(sellerId, "Seller ID cannot be null");
        Objects.requireNonNull(pageable, "Pageable cannot be null");
        Page<FlashSaleCampaign> page = campaignRepository.findBySellerId(sellerId, pageable);
        return PagedResponse.of(page.map(SellerCampaignResponse::from));
    }

    @Transactional(readOnly = true)
    public List<FlashSaleCampaign> getProductCampaigns(UUID productId) {
        return campaignRepository.findByProductId(productId);
    }

    @Transactional(readOnly = true)
    public List<FlashSaleCampaign> getActiveCampaigns() {
        return campaignRepository.findActiveCampaignsWithinWindow(CampaignStatus.ACTIVE, Instant.now());
    }

    @Transactional(readOnly = true)
    public PagedResponse<PublicCampaignResponse> getActiveCampaigns(Pageable pageable) {
        Objects.requireNonNull(pageable, "Pageable cannot be null");
        Instant now = Instant.now();
        Page<FlashSaleCampaign> page = campaignRepository.findActiveCampaignsWithinWindow(
                CampaignStatus.ACTIVE, now, pageable);
        return PagedResponse.of(page.map(PublicCampaignResponse::from));
    }

    @Transactional(readOnly = true)
    public PublicCampaignResponse getPublicActiveCampaign(UUID campaignId) {
        Objects.requireNonNull(campaignId, "Campaign ID cannot be null");
        FlashSaleCampaign campaign = getCampaign(campaignId);
        Instant now = Instant.now();
        if (campaign.getStatus() != CampaignStatus.ACTIVE
                || campaign.getStartsAt().isAfter(now)
                || !campaign.getEndsAt().isAfter(now)) {
            throw new CampaignNotFoundException("Active campaign not found with id: " + campaignId);
        }
        return PublicCampaignResponse.from(campaign);
    }

    // =========================================================================
    // SELLER DTO-MAPPED OPERATIONS (maps inside transaction for open-in-view=false)
    // =========================================================================

    @Transactional
    public SellerCampaignResponse createSellerCampaign(UUID sellerId, CreateCampaignRequest request) {
        Objects.requireNonNull(request, "CreateCampaignRequest cannot be null");
        FlashSaleCampaign campaign = createCampaign(
                sellerId,
                request.productId(),
                request.name(),
                request.description(),
                request.campaignPrice(),
                request.requestedQuantity(),
                request.perCustomerLimit(),
                request.idempotencyKey(),
                request.startsAt(),
                request.endsAt()
        );
        return SellerCampaignResponse.from(campaign);
    }

    @Transactional(readOnly = true)
    public SellerCampaignResponse getSellerCampaignResponse(UUID sellerId, UUID campaignId) {
        return SellerCampaignResponse.from(getSellerCampaign(sellerId, campaignId));
    }

    @Transactional
    public SellerCampaignResponse scheduleSellerCampaign(UUID sellerId, UUID campaignId) {
        return SellerCampaignResponse.from(scheduleCampaign(sellerId, campaignId));
    }

    @Transactional
    public SellerCampaignResponse activateSellerCampaign(UUID sellerId, UUID campaignId) {
        return SellerCampaignResponse.from(activateCampaign(sellerId, campaignId));
    }

    @Transactional
    public SellerCampaignResponse cancelSellerCampaign(UUID sellerId, UUID campaignId) {
        return SellerCampaignResponse.from(cancelCampaign(sellerId, campaignId));
    }

    @Transactional
    public SellerCampaignResponse endSellerCampaign(UUID sellerId, UUID campaignId) {
        return SellerCampaignResponse.from(endCampaign(sellerId, campaignId));
    }

    // =========================================================================
    // HELPER & VALIDATION METHODS
    // =========================================================================

    // =========================================================================
    // PENDING RESERVATION CLEANUP (used by cancelCampaign and endCampaign)
    // =========================================================================

    /**
     * Atomically cancels all PENDING reservations for a campaign that is about to be
     * cancelled or ended.  The campaign row lock MUST already be held by the caller.
     *
     * Lock order respected: campaign (caller) → reservation (PESSIMISTIC_WRITE) → counter (PESSIMISTIC_WRITE).
     * This is consistent with confirmReservation, cancelReservation, and expireReservation.
     *
     * After this method returns:
     * - campaign.pendingQuantity == 0
     * - Every previously-PENDING reservation has status CANCELLED
     * - Every affected customer counter has its reservedQuantity decremented
     */
    private void cancelPendingReservationsForCampaign(FlashSaleCampaign campaign) {
        List<FlashSaleReservation> pendingReservations =
                reservationRepository.findByCampaignIdAndStatus(campaign.getId(), ReservationStatus.PENDING);

        for (FlashSaleReservation reservation : pendingReservations) {
            // Re-acquire reservation lock (campaign lock is already held by caller)
            FlashSaleReservation lockedReservation = reservationRepository
                    .findByIdWithPessimisticLock(reservation.getId())
                    .orElse(null);

            if (lockedReservation == null || lockedReservation.getStatus() != ReservationStatus.PENDING) {
                // Concurrently transitioned by another worker — skip to avoid double accounting
                continue;
            }

            int qty = lockedReservation.getQuantity();
            lockedReservation.setStatus(ReservationStatus.CANCELLED);
            campaign.setPendingQuantity(campaign.getPendingQuantity() - qty);

            // Lock and update the customer counter (3rd in lock order)
            customerCounterRepository
                    .findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(
                            campaign.getId(), lockedReservation.getCustomer().getId())
                    .ifPresent(counter -> {
                        counter.setReservedQuantity(Math.max(0, counter.getReservedQuantity() - qty));
                        customerCounterRepository.saveAndFlush(counter);
                    });

            reservationRepository.saveAndFlush(lockedReservation);
        }

        // Fail fast if accounting is inconsistent — let the transaction roll back
        if (campaign.getPendingQuantity() != 0) {
            throw new IllegalStateException(
                    "Campaign accounting inconsistency: pendingQuantity should be 0 after " +
                    "cancelling all PENDING reservations, but got: " + campaign.getPendingQuantity());
        }
    }

    private Product findAndVerifySellerOwnership(UUID sellerId, UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found with id: " + productId));

        if (!product.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to manage campaigns for this product");
        }

        return product;
    }

    private void validateCreationParameters(
            UUID sellerId,
            UUID productId,
            String name,
            BigDecimal campaignPrice,
            int requestedQuantity,
            int perCustomerLimit,
            String idempotencyKey,
            Instant startsAt,
            Instant endsAt
    ) {
        Objects.requireNonNull(sellerId, "Seller ID cannot be null");
        Objects.requireNonNull(productId, "Product ID cannot be null");
        Objects.requireNonNull(name, "Campaign name cannot be null");
        Objects.requireNonNull(campaignPrice, "Campaign price cannot be null");
        Objects.requireNonNull(idempotencyKey, "Idempotency key cannot be null");
        Objects.requireNonNull(startsAt, "Start time cannot be null");
        Objects.requireNonNull(endsAt, "End time cannot be null");

        if (name.isBlank() || name.length() > 200) {
            throw new IllegalArgumentException("Campaign name must be between 1 and 200 characters");
        }

        if (campaignPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Campaign price must be non-negative");
        }

        if (requestedQuantity <= 0) {
            throw new IllegalArgumentException("Requested quantity must be greater than zero");
        }

        if (perCustomerLimit < 1) {
            throw new IllegalArgumentException("Per-customer limit must be at least 1");
        }

        if (!endsAt.isAfter(startsAt)) {
            throw new InvalidCampaignTimeWindowException("Campaign end time must be after start time");
        }

        if (!endsAt.isAfter(Instant.now())) {
            throw new InvalidCampaignTimeWindowException("Campaign end time cannot be in the past");
        }
    }
}
