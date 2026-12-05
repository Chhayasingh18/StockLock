package com.stocklock.flashsale.repository;

import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FlashSaleReservationRepository extends JpaRepository<FlashSaleReservation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM FlashSaleReservation r WHERE r.id = :id")
    Optional<FlashSaleReservation> findByIdWithPessimisticLock(@Param("id") UUID id);

    @Query("SELECT r.campaign.id FROM FlashSaleReservation r WHERE r.id = :id")
    Optional<UUID> findCampaignIdById(@Param("id") UUID id);

    List<FlashSaleReservation> findByCampaignId(UUID campaignId);

    Page<FlashSaleReservation> findByCampaignId(UUID campaignId, Pageable pageable);

    List<FlashSaleReservation> findByCustomerId(UUID customerId);

    Page<FlashSaleReservation> findByCustomerId(UUID customerId, Pageable pageable);

    List<FlashSaleReservation> findByCampaignIdAndStatus(UUID campaignId, ReservationStatus status);

    Optional<FlashSaleReservation> findByCustomerIdAndIdempotencyKey(UUID customerId, String idempotencyKey);

    boolean existsByCustomerIdAndIdempotencyKey(UUID customerId, String idempotencyKey);

    @Query("""
        SELECT r FROM FlashSaleReservation r
        WHERE r.status = :status
          AND r.expiresAt <= :now
    """)
    List<FlashSaleReservation> findExpiredReservations(
        @Param("status") ReservationStatus status,
        @Param("now") Instant now
    );

    /**
     * Returns only IDs of PENDING reservations whose expiration timestamp has passed.
     * Returns a scalar projection so no FlashSaleReservation entity is loaded into the
     * caller's L1 persistence context, preventing stale-read issues in bulk-expiration workers.
     */
    @Query("""
        SELECT r.id FROM FlashSaleReservation r
        WHERE r.status = :status
          AND r.expiresAt <= :now
    """)
    List<UUID> findExpiredReservationIds(
        @Param("status") ReservationStatus status,
        @Param("now") Instant now
    );
}
