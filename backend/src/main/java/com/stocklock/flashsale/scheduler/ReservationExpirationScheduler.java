package com.stocklock.flashsale.scheduler;

import com.stocklock.flashsale.service.FlashSaleReservationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Scheduled worker that periodically triggers bulk expiration of past-due
 * PENDING flash-sale reservations via {@link FlashSaleReservationService#expirePendingReservations(Instant)}.
 *
 * <p>Safe for multi-instance deployments without external distributed locks because
 * the underlying service uses {@code Propagation.NOT_SUPPORTED} with per-item
 * {@code REQUIRES_NEW} transactions, consistent pessimistic row-lock ordering, and
 * post-lock status rechecks.</p>
 */
@Component
@ConditionalOnProperty(name = "stocklock.expiration.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ReservationExpirationScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpirationScheduler.class);

    private final FlashSaleReservationService reservationService;

    public ReservationExpirationScheduler(FlashSaleReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelayString = "${stocklock.expiration.scheduler.fixed-delay-ms:60000}")
    public void expirePendingReservations() {
        log.debug("Starting scheduled pending reservation expiration sweep");
        try {
            int expiredCount = reservationService.expirePendingReservations(Instant.now());
            if (expiredCount > 0) {
                log.info("Scheduled expiration sweep transitioned {} reservation(s) to EXPIRED", expiredCount);
            }
        } catch (RuntimeException ex) {
            log.error("Unexpected failure during scheduled reservation expiration sweep: {}", ex.getMessage(), ex);
        }
    }
}
