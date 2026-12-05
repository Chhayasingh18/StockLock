package com.stocklock.flashsale.repository;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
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
public interface FlashSaleCampaignRepository extends JpaRepository<FlashSaleCampaign, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM FlashSaleCampaign c WHERE c.id = :id")
    Optional<FlashSaleCampaign> findByIdWithPessimisticLock(@Param("id") UUID id);

    List<FlashSaleCampaign> findBySellerId(UUID sellerId);

    Page<FlashSaleCampaign> findBySellerId(UUID sellerId, Pageable pageable);

    List<FlashSaleCampaign> findByProductId(UUID productId);

    Page<FlashSaleCampaign> findByProductId(UUID productId, Pageable pageable);

    List<FlashSaleCampaign> findByStatus(CampaignStatus status);

    List<FlashSaleCampaign> findByProductIdAndStatus(UUID productId, CampaignStatus status);

    boolean existsBySellerIdAndIdempotencyKey(UUID sellerId, String idempotencyKey);

    Optional<FlashSaleCampaign> findBySellerIdAndIdempotencyKey(UUID sellerId, String idempotencyKey);

    @Query("""
        SELECT c FROM FlashSaleCampaign c
        WHERE c.status = :status
          AND c.startsAt <= :now
          AND c.endsAt > :now
    """)
    List<FlashSaleCampaign> findActiveCampaignsWithinWindow(
        @Param("status") CampaignStatus status,
        @Param("now") Instant now
    );

    @Query("""
        SELECT c FROM FlashSaleCampaign c
        WHERE c.status = :status
          AND c.startsAt <= :now
          AND c.endsAt > :now
    """)
    Page<FlashSaleCampaign> findActiveCampaignsWithinWindow(
        @Param("status") CampaignStatus status,
        @Param("now") Instant now,
        Pageable pageable
    );
}
