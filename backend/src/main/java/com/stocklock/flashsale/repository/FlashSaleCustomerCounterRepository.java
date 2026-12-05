package com.stocklock.flashsale.repository;

import com.stocklock.flashsale.entity.FlashSaleCustomerCounter;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounterId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FlashSaleCustomerCounterRepository extends JpaRepository<FlashSaleCustomerCounter, FlashSaleCustomerCounterId> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM FlashSaleCustomerCounter c WHERE c.id.campaignId = :campaignId AND c.id.customerId = :customerId")
    Optional<FlashSaleCustomerCounter> findByIdCampaignIdAndIdCustomerIdWithPessimisticLock(@Param("campaignId") UUID campaignId, @Param("customerId") UUID customerId);

    Optional<FlashSaleCustomerCounter> findByIdCampaignIdAndIdCustomerId(UUID campaignId, UUID customerId);

    List<FlashSaleCustomerCounter> findByIdCampaignId(UUID campaignId);

    List<FlashSaleCustomerCounter> findByIdCustomerId(UUID customerId);

    boolean existsByIdCampaignIdAndIdCustomerId(UUID campaignId, UUID customerId);
}
