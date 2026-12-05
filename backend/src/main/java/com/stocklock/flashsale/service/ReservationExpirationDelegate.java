package com.stocklock.flashsale.service;

import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.exception.CampaignNotFoundException;
import com.stocklock.flashsale.exception.InvalidReservationStateException;
import com.stocklock.flashsale.exception.ReservationNotFoundException;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Thin delegate that runs each single-reservation expiration in its own
 * REQUIRES_NEW transaction, so bulk-expiration callers get per-reservation
 * failure isolation and no stale Hibernate L1 cache bleed-over.
 *
 * <p>Dependency direction: FlashSaleReservationService → ReservationExpirationDelegate → Repositories.
 * No circular dependency is introduced.</p>
 *
 * <p>Lock ordering preserved: campaign (PESSIMISTIC_WRITE) → reservation (PESSIMISTIC_WRITE)
 * → customer-counter (PESSIMISTIC_WRITE) — identical to the original expireReservation path.</p>
 */
@Service
public class ReservationExpirationDelegate {

    private final FlashSaleReservationRepository reservationRepository;
    private final FlashSaleCampaignRepository campaignRepository;
    private final FlashSaleCustomerCounterRepository customerCounterRepository;

    public ReservationExpirationDelegate(
            FlashSaleReservationRepository reservationRepository,
            FlashSaleCampaignRepository campaignRepository,
            FlashSaleCustomerCounterRepository customerCounterRepository) {
        this.reservationRepository = reservationRepository;
        this.campaignRepository = campaignRepository;
        this.customerCounterRepository = customerCounterRepository;
    }

    /**
     * Expires a single reservation within the caller's transaction (or a new one if none exists).
     * Used by {@link FlashSaleReservationService#expireReservation(UUID)} so single-reservation
     * callers participate in any existing transaction and hold only one database connection.
     */
    @Transactional
    public boolean expireOne(UUID reservationId) {
        return doExpire(reservationId);
    }

    /**
     * Expires a single reservation in its own REQUIRES_NEW transaction.
     * Used by bulk-expiration callers when no uncommitted outer transaction is active,
     * providing per-reservation failure isolation and a fresh Hibernate L1 cache.
     *
     * <p>Returns {@code true} if the reservation was transitioned to EXPIRED in this call.
     * Returns {@code false} if the reservation was already EXPIRED (idempotent).
     * Throws {@link InvalidReservationStateException} if the reservation is CONFIRMED or CANCELLED —
     * the caller (bulk worker) catches this and skips the candidate.</p>
     *
     * <p>Failure contract: any unexpected runtime exception propagates out of this method and
     * causes this single REQUIRES_NEW transaction to roll back. The caller's outer transaction
     * is unaffected because REQUIRES_NEW suspends it.</p>
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireOneInNewTransaction(UUID reservationId) {
        return doExpire(reservationId);
    }

    private boolean doExpire(UUID reservationId) {
        // Resolve campaign ID via scalar projection — no FlashSaleReservation entity loaded
        // into this transaction's L1 cache before the pessimistic locks are acquired.
        final UUID campaignId = reservationRepository.findCampaignIdById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(
                        "Reservation not found with id: " + reservationId));

        // Lock 1: Campaign (highest in hierarchy)
        FlashSaleCampaign campaign = campaignRepository.findByIdWithPessimisticLock(campaignId)
                .orElseThrow(() -> new CampaignNotFoundException(
                        "Campaign not found with id: " + campaignId));

        // Lock 2: Reservation (freshly loaded after campaign lock is held)
        FlashSaleReservation reservation = reservationRepository.findByIdWithPessimisticLock(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(
                        "Reservation not found with id: " + reservationId));

        // Post-lock state recheck — another concurrent transaction may have already
        // confirmed, cancelled, or expired this reservation while we were waiting on locks.
        if (reservation.getStatus() == ReservationStatus.EXPIRED) {
            // Already expired by a concurrent worker — idempotent, nothing to do.
            return false;
        }
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            // CONFIRMED or CANCELLED — no accounting to adjust; signal caller to skip.
            throw new InvalidReservationStateException(
                    "Only PENDING reservations can be expired, current status: " + reservation.getStatus());
        }

        Instant now = Instant.now();
        if (reservation.getExpiresAt().isAfter(now)) {
            // Reservation was not yet expired at the time we acquired the lock —
            // this can happen if clocks drift slightly or expiry was updated concurrently.
            throw new InvalidReservationStateException(
                    "Reservation has not reached its expiration time");
        }

        // Transition PENDING → EXPIRED and update accounting atomically within this transaction.
        int qty = reservation.getQuantity();
        reservation.setStatus(ReservationStatus.EXPIRED);
        campaign.setPendingQuantity(campaign.getPendingQuantity() - qty);

        // Lock 3: Customer counter (lowest in hierarchy)
        customerCounterRepository
                .findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(
                        campaign.getId(), reservation.getCustomer().getId())
                .ifPresent(c -> {
                    c.setReservedQuantity(Math.max(0, c.getReservedQuantity() - qty));
                    customerCounterRepository.saveAndFlush(c);
                });

        campaignRepository.saveAndFlush(campaign);
        reservationRepository.saveAndFlush(reservation);
        return true;
    }
}
