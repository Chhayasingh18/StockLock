package com.stocklock.flashsale.service;

import com.stocklock.flashsale.dto.CreateReservationRequest;
import com.stocklock.flashsale.dto.ReservationCreationResult;
import com.stocklock.flashsale.dto.ReservationResponse;
import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounter;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.exception.CampaignNotFoundException;
import com.stocklock.flashsale.exception.ConflictingIdempotencyKeyException;
import com.stocklock.flashsale.exception.CustomerNotEligibleException;
import com.stocklock.flashsale.exception.CustomerPurchaseLimitExceededException;
import com.stocklock.flashsale.exception.InsufficientCampaignStockException;
import com.stocklock.flashsale.exception.InvalidCampaignStateException;
import com.stocklock.flashsale.exception.InvalidCampaignTimeWindowException;
import com.stocklock.flashsale.exception.InvalidReservationQuantityException;
import com.stocklock.flashsale.exception.InvalidReservationStateException;
import com.stocklock.flashsale.exception.ReservationExpiredException;
import com.stocklock.flashsale.exception.ReservationNotFoundException;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.product.dto.PagedResponse;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
@Service
public class FlashSaleReservationService {

    private static final Logger log = LoggerFactory.getLogger(FlashSaleReservationService.class);

    public static final Duration DEFAULT_RESERVATION_TTL = Duration.ofMinutes(10);

    private final FlashSaleReservationRepository reservationRepository;
    private final FlashSaleCampaignRepository campaignRepository;
    private final FlashSaleCustomerCounterRepository customerCounterRepository;
    private final UserAccountRepository userAccountRepository;
    private final ReservationExpirationDelegate expirationDelegate;

    public FlashSaleReservationService(FlashSaleReservationRepository reservationRepository,
                                       FlashSaleCampaignRepository campaignRepository,
                                       FlashSaleCustomerCounterRepository customerCounterRepository,
                                       UserAccountRepository userAccountRepository,
                                       ReservationExpirationDelegate expirationDelegate) {
        this.reservationRepository = reservationRepository;
        this.campaignRepository = campaignRepository;
        this.customerCounterRepository = customerCounterRepository;
        this.userAccountRepository = userAccountRepository;
        this.expirationDelegate = expirationDelegate;
    }

    // =========================================================================
    // RESERVATION CREATION
    // =========================================================================

    private record CreationOutcome(FlashSaleReservation reservation, boolean newlyCreated) {}

    @Transactional
    public ReservationCreationResult createCustomerReservation(UUID customerId, CreateReservationRequest request) {
        Objects.requireNonNull(request, "CreateReservationRequest cannot be null");
        CreationOutcome outcome = createReservationInternal(
                customerId,
                request.campaignId(),
                request.quantity(),
                request.idempotencyKey(),
                DEFAULT_RESERVATION_TTL
        );
        return new ReservationCreationResult(
                ReservationResponse.from(outcome.reservation()),
                outcome.newlyCreated()
        );
    }

    @Transactional
    public FlashSaleReservation createReservation(UUID customerId, UUID campaignId, int quantity, String idempotencyKey) {
        return createReservationInternal(customerId, campaignId, quantity, idempotencyKey, DEFAULT_RESERVATION_TTL).reservation();
    }

    @Transactional
    public FlashSaleReservation createReservation(
            UUID customerId,
            UUID campaignId,
            int quantity,
            String idempotencyKey,
            Duration ttl
    ) {
        return createReservationInternal(customerId, campaignId, quantity, idempotencyKey, ttl).reservation();
    }

    private CreationOutcome createReservationInternal(
            UUID customerId,
            UUID campaignId,
            int quantity,
            String idempotencyKey,
            Duration ttl
    ) {
        // Step 1: Validate input parameters
        validateCreationParameters(customerId, campaignId, quantity, idempotencyKey, ttl);

        // Step 2: Acquire PESSIMISTIC_WRITE lock on Customer (1st in global lock hierarchy)
        // Serializes concurrent reservation creation per customer across all campaigns so
        // idempotency checks and inserts on (customer_id, idempotency_key) are race-free.
        UserAccount customer = validateAndGetLockedCustomer(customerId);

        // Step 3: Check idempotency under customer lock
        Optional<FlashSaleReservation> existingOpt =
                reservationRepository.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey);
        if (existingOpt.isPresent()) {
            FlashSaleReservation existing = existingOpt.get();
            if (existing.getCampaign().getId().equals(campaignId) && existing.getQuantity() == quantity) {
                return new CreationOutcome(existing, false);
            }
            throw new ConflictingIdempotencyKeyException(
                    "Idempotency key has already been used with different request parameters: " + idempotencyKey);
        }

        // Step 4: Acquire PESSIMISTIC_WRITE lock on Campaign (2nd in global lock hierarchy)
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException("Campaign not found with id: " + campaignId));

        if (campaign.getStatus() != CampaignStatus.ACTIVE) {
            throw new InvalidCampaignStateException("Cannot reserve from campaign in status: " + campaign.getStatus());
        }

        Instant now = Instant.now();
        if (now.isBefore(campaign.getStartsAt())) {
            throw new InvalidCampaignTimeWindowException("Campaign has not started yet");
        }
        if (!campaign.getEndsAt().isAfter(now)) {
            throw new InvalidCampaignTimeWindowException("Campaign has already ended");
        }

        // Step 5: Acquire PESSIMISTIC_WRITE lock on Customer Counter (3rd in global lock hierarchy)
        Optional<FlashSaleCustomerCounter> counterOpt =
                customerCounterRepository.findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(campaignId, customerId);

        int currentReserved = counterOpt.map(FlashSaleCustomerCounter::getReservedQuantity).orElse(0);
        int perCustomerLimit = campaign.getPerCustomerLimit();
        if (currentReserved + quantity > perCustomerLimit) {
            throw new CustomerPurchaseLimitExceededException(
                    String.format("Requested quantity %d exceeds per-customer limit of %d (already reserved: %d)",
                            quantity, perCustomerLimit, currentReserved)
            );
        }

        // Step 6: Validate Campaign Stock Availability
        int availableToReserve = campaign.getAllocatedRemainingQuantity() - campaign.getPendingQuantity();
        if (availableToReserve < quantity) {
            throw new InsufficientCampaignStockException(
                    String.format("Insufficient campaign stock. Available: %d, Requested: %d",
                            availableToReserve, quantity)
            );
        }

        // Step 7: Update Campaign and Customer Counter
        campaign.setPendingQuantity(campaign.getPendingQuantity() + quantity);

        if (counterOpt.isPresent()) {
            FlashSaleCustomerCounter counter = counterOpt.get();
            counter.setReservedQuantity(currentReserved + quantity);
            customerCounterRepository.saveAndFlush(counter);
        } else {
            FlashSaleCustomerCounter newCounter = new FlashSaleCustomerCounter(campaign, customer, quantity);
            try {
                customerCounterRepository.saveAndFlush(newCounter);
            } catch (DataIntegrityViolationException ex) {
                // Handle concurrent creation race on composite primary key
                FlashSaleCustomerCounter lockedCounter = customerCounterRepository
                        .findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(campaignId, customerId)
                        .orElseThrow(() -> ex);
                int recheckedReserved = lockedCounter.getReservedQuantity();
                if (recheckedReserved + quantity > perCustomerLimit) {
                    throw new CustomerPurchaseLimitExceededException(
                            String.format("Requested quantity %d exceeds per-customer limit of %d (already reserved: %d)",
                                    quantity, perCustomerLimit, recheckedReserved)
                    );
                }
                lockedCounter.setReservedQuantity(recheckedReserved + quantity);
                customerCounterRepository.saveAndFlush(lockedCounter);
            }
        }

        // Step 8: Create and Save Reservation
        Instant expiresAt = now.plus(ttl);
        FlashSaleReservation reservation = new FlashSaleReservation(
                campaign,
                customer,
                quantity,
                idempotencyKey,
                expiresAt
        );

        reservation = reservationRepository.saveAndFlush(reservation);
        campaignRepository.saveAndFlush(campaign);
        return new CreationOutcome(reservation, true);
    }

    // =========================================================================
    // RESERVATION CONFIRMATION (PENDING -> CONFIRMED)
    // =========================================================================

    @Transactional(noRollbackFor = ReservationExpiredException.class)
    public FlashSaleReservation confirmReservation(UUID customerId, UUID reservationId) {
        // Resolve campaign id via scalar projection so the reservation entity is NOT loaded
        // into the JPA persistence context before locks are acquired (avoids stale L1 cache).
        final UUID confirmCampaignId = reservationRepository.findCampaignIdById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException("Reservation not found with id: " + reservationId));

        // Step 1: Lock Campaign First
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(confirmCampaignId)
                .orElseThrow(() -> new CampaignNotFoundException(
                        "Campaign not found with id: " + confirmCampaignId));

        // Step 2: Lock Reservation Second (freshly loaded after locks are acquired)
        FlashSaleReservation reservation = reservationRepository.findByIdWithPessimisticLock(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException("Reservation not found with id: " + reservationId));

        if (customerId != null && !reservation.getCustomer().getId().equals(customerId)) {
            throw new AccessDeniedException("You do not have permission to confirm this reservation");
        }

        // Idempotent check
        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            return reservation;
        }

        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new InvalidReservationStateException("Cannot confirm reservation in status: " + reservation.getStatus());
        }

        // Check expiration
        Instant now = Instant.now();
        if (!reservation.getExpiresAt().isAfter(now)) {
            // Expire inline
            reservation.setStatus(ReservationStatus.EXPIRED);
            int qty = reservation.getQuantity();
            campaign.setPendingQuantity(campaign.getPendingQuantity() - qty);

            customerCounterRepository
                    .findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(campaign.getId(), reservation.getCustomer().getId())
                    .ifPresent(c -> {
                        c.setReservedQuantity(Math.max(0, c.getReservedQuantity() - qty));
                        customerCounterRepository.saveAndFlush(c);
                    });

            campaignRepository.saveAndFlush(campaign);
            reservationRepository.saveAndFlush(reservation);
            throw new ReservationExpiredException("Reservation has expired and cannot be confirmed");
        }

        // Transition PENDING -> CONFIRMED
        int qty = reservation.getQuantity();
        reservation.setStatus(ReservationStatus.CONFIRMED);

        // Accounting: pending decreases, allocated_remaining decreases, sold increases
        campaign.setPendingQuantity(campaign.getPendingQuantity() - qty);
        campaign.setAllocatedRemainingQuantity(campaign.getAllocatedRemainingQuantity() - qty);
        campaign.setSoldQuantity(campaign.getSoldQuantity() + qty);

        // Customer counter reserved_quantity remains unchanged (confirmed purchases count toward per-customer limit)
        campaignRepository.saveAndFlush(campaign);
        return reservationRepository.saveAndFlush(reservation);
    }

    // =========================================================================
    // RESERVATION CANCELLATION (PENDING -> CANCELLED)
    // =========================================================================

    @Transactional
    public FlashSaleReservation cancelReservation(UUID customerId, UUID reservationId) {
        // Resolve campaign id via scalar projection so the reservation entity is NOT loaded
        // into the JPA persistence context before locks are acquired (avoids stale L1 cache).
        final UUID cancelCampaignId = reservationRepository.findCampaignIdById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException("Reservation not found with id: " + reservationId));

        // Step 1: Lock Campaign First
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(cancelCampaignId)
                .orElseThrow(() -> new CampaignNotFoundException(
                        "Campaign not found with id: " + cancelCampaignId));

        // Step 2: Lock Reservation Second (freshly loaded after locks are acquired)
        FlashSaleReservation reservation = reservationRepository.findByIdWithPessimisticLock(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException("Reservation not found with id: " + reservationId));

        if (customerId != null && !reservation.getCustomer().getId().equals(customerId)) {
            throw new AccessDeniedException("You do not have permission to cancel this reservation");
        }

        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            return reservation;
        }

        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new InvalidReservationStateException("Cannot cancel reservation in status: " + reservation.getStatus());
        }

        int qty = reservation.getQuantity();
        reservation.setStatus(ReservationStatus.CANCELLED);
        campaign.setPendingQuantity(campaign.getPendingQuantity() - qty);

        // Decrement customer counter reserved_quantity
        customerCounterRepository
                .findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(campaign.getId(), reservation.getCustomer().getId())
                .ifPresent(c -> {
                    c.setReservedQuantity(Math.max(0, c.getReservedQuantity() - qty));
                    customerCounterRepository.saveAndFlush(c);
                });

        campaignRepository.saveAndFlush(campaign);
        return reservationRepository.saveAndFlush(reservation);
    }

    // =========================================================================
    // RESERVATION EXPIRATION (PENDING -> EXPIRED)
    // =========================================================================

    /**
     * Expires a single reservation. Delegates to {@link ReservationExpirationDelegate#expireOne}
     * which runs in its own REQUIRES_NEW transaction (preserving the same lock ordering and
     * post-lock state rechecks as the original implementation).
     *
     * <p>Returns the reservation in its final state. Callers may receive:</p>
     * <ul>
     *   <li>The expired reservation if it was successfully transitioned PENDING → EXPIRED.</li>
     *   <li>The unchanged reservation if it was already EXPIRED (idempotent).</li>
     *   <li>{@link InvalidReservationStateException} if it is CONFIRMED or CANCELLED.</li>
     * </ul>
     */
    @Transactional
    public FlashSaleReservation expireReservation(UUID reservationId) {
        expirationDelegate.expireOne(reservationId);
        // Re-read the reservation after the REQUIRES_NEW transaction has committed.
        return reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(
                        "Reservation not found with id: " + reservationId));
    }

    /**
     * Bulk-expires all PENDING reservations whose expiration timestamp has passed.
     *
     * <p>Design guarantees:</p>
     * <ul>
     *   <li>Candidate IDs are fetched as a scalar projection — no FlashSaleReservation
     *       entities are loaded into this method's L1 persistence context.</li>
     *   <li>Each candidate is processed via {@link ReservationExpirationDelegate#expireOneInNewTransaction}
     *       in its own REQUIRES_NEW transaction, so one failure does not roll back
     *       successfully-processed candidates and an active caller transaction is suspended.</li>
     *   <li>Concurrent workers that race on the same candidate are safely handled:
     *       {@link InvalidReservationStateException} (non-PENDING) is caught and skipped;
     *       the reservation that was already EXPIRED by another worker returns false and
     *       is also silently skipped.</li>
     *   <li>Unexpected failures (e.g., database connectivity) are logged and skipped so
     *       the worker continues processing remaining candidates.</li>
     * </ul>
     *
     * @return number of reservations successfully transitioned to EXPIRED in this call.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int expirePendingReservations(Instant now) {
        // Fetch IDs only — no entity loaded into L1 cache.
        List<UUID> candidateIds =
                reservationRepository.findExpiredReservationIds(ReservationStatus.PENDING, now);

        int count = 0;
        for (UUID id : candidateIds) {
            try {
                boolean expired = expirationDelegate.expireOneInNewTransaction(id);
                if (expired) {
                    count++;
                }
                // expired == false → already EXPIRED by a concurrent worker; skip silently.
            } catch (InvalidReservationStateException ignored) {
                // Reservation was confirmed or cancelled between candidate selection and
                // lock acquisition. Correct behaviour — do not expire it.
            } catch (ReservationNotFoundException ignored) {
                // Reservation was deleted between candidate selection and processing.
                // Unlikely in production but safe to skip.
            } catch (RuntimeException ex) {
                // Unexpected per-reservation failure: the REQUIRES_NEW transaction rolled back
                // only this candidate. Log and continue so remaining candidates are processed
                // and previously-committed expirations remain intact. Fatal Errors are not caught.
                log.warn("Unexpected failure expiring reservation {} during bulk expiration: {}",
                        id, ex.getMessage(), ex);
            }
        }
        return count;
    }

    // =========================================================================
    // READ-ONLY QUERIES
    // =========================================================================

    @Transactional(readOnly = true)
    public FlashSaleReservation getReservation(UUID reservationId) {
        return reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException("Reservation not found with id: " + reservationId));
    }

    @Transactional(readOnly = true)
    public FlashSaleReservation getCustomerReservation(UUID customerId, UUID reservationId) {
        FlashSaleReservation reservation = getReservation(reservationId);
        if (!reservation.getCustomer().getId().equals(customerId)) {
            throw new AccessDeniedException("You do not have permission to view this reservation");
        }
        return reservation;
    }

    @Transactional(readOnly = true)
    public List<FlashSaleReservation> getCustomerReservations(UUID customerId) {
        return reservationRepository.findByCustomerId(customerId);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReservationResponse> getCustomerReservations(UUID customerId, Pageable pageable) {
        Objects.requireNonNull(customerId, "Customer ID cannot be null");
        Objects.requireNonNull(pageable, "Pageable cannot be null");
        Page<FlashSaleReservation> page = reservationRepository.findByCustomerId(customerId, pageable);
        return PagedResponse.of(page.map(ReservationResponse::from));
    }

    // =========================================================================
    // CUSTOMER DTO-MAPPED OPERATIONS (maps inside transaction for open-in-view=false)
    // =========================================================================

    @Transactional(readOnly = true)
    public ReservationResponse getCustomerReservationResponse(UUID customerId, UUID reservationId) {
        return ReservationResponse.from(getCustomerReservation(customerId, reservationId));
    }

    @Transactional(noRollbackFor = ReservationExpiredException.class)
    public ReservationResponse confirmCustomerReservation(UUID customerId, UUID reservationId) {
        return ReservationResponse.from(confirmReservation(customerId, reservationId));
    }

    @Transactional
    public ReservationResponse cancelCustomerReservation(UUID customerId, UUID reservationId) {
        return ReservationResponse.from(cancelReservation(customerId, reservationId));
    }

    @Transactional(readOnly = true)
    public List<FlashSaleReservation> getCampaignReservations(UUID campaignId) {
        return reservationRepository.findByCampaignId(campaignId);
    }

    @Transactional(readOnly = true)
    public Optional<FlashSaleCustomerCounter> getCustomerCounter(UUID campaignId, UUID customerId) {
        return customerCounterRepository.findByIdCampaignIdAndIdCustomerId(campaignId, customerId);
    }

    // =========================================================================
    // HELPER & VALIDATION METHODS
    // =========================================================================

    private UserAccount validateAndGetLockedCustomer(UUID customerId) {
        UserAccount user = userAccountRepository.findByIdWithPessimisticLock(customerId)
                .orElseThrow(() -> new CustomerNotEligibleException("Customer account not found: " + customerId));

        if (!user.isEnabled()) {
            throw new CustomerNotEligibleException("Customer account is disabled: " + customerId);
        }

        if (user.getRole() != UserRole.CUSTOMER) {
            throw new CustomerNotEligibleException("User is not a customer, role: " + user.getRole());
        }

        return user;
    }

    private void validateCreationParameters(
            UUID customerId,
            UUID campaignId,
            int quantity,
            String idempotencyKey,
            Duration ttl
    ) {
        Objects.requireNonNull(customerId, "Customer ID cannot be null");
        Objects.requireNonNull(campaignId, "Campaign ID cannot be null");
        Objects.requireNonNull(idempotencyKey, "Idempotency key cannot be null");
        Objects.requireNonNull(ttl, "Reservation TTL cannot be null");

        if (quantity < 1) {
            throw new InvalidReservationQuantityException("Reservation quantity must be at least 1");
        }

        if (idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new IllegalArgumentException("Idempotency key must be between 1 and 64 characters");
        }

        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("Reservation TTL must be greater than zero");
        }
    }
}
