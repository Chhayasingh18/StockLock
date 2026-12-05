package com.stocklock.flashsale.service;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounter;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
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
import com.stocklock.inventory.dto.InitializeInventoryRequest;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.inventory.service.InventoryService;
import com.stocklock.product.entity.Product;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("FlashSaleReservationService Integration Tests")
class FlashSaleReservationServiceIntegrationTest {

    @Autowired private FlashSaleReservationService reservationService;
    @Autowired private FlashSaleCampaignService campaignService;
    @Autowired private FlashSaleCampaignRepository campaignRepository;
    @Autowired private FlashSaleReservationRepository reservationRepository;
    @Autowired private FlashSaleCustomerCounterRepository counterRepository;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private InventoryService inventoryService;
    @Autowired private ProductRepository productRepository;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private UserAccount seller;
    private UserAccount customer1;
    private UserAccount customer2;
    private Product product;
    private FlashSaleCampaign activeCampaign;

    // Campaign times: already started, ends in 24 hours
    private static final Instant NOW_MINUS_1H = Instant.now().minus(1, ChronoUnit.HOURS);
    private static final Instant NOW_PLUS_24H = Instant.now().plus(24, ChronoUnit.HOURS);

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        counterRepository.deleteAll();
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        seller = userAccountRepository.save(new UserAccount(
                "seller@test.io",
                passwordEncoder.encode("Password1!"),
                "Test Seller",
                UserRole.SELLER
        ));

        customer1 = userAccountRepository.save(new UserAccount(
                "customer1@test.io",
                passwordEncoder.encode("Password1!"),
                "Customer One",
                UserRole.CUSTOMER
        ));

        customer2 = userAccountRepository.save(new UserAccount(
                "customer2@test.io",
                passwordEncoder.encode("Password1!"),
                "Customer Two",
                UserRole.CUSTOMER
        ));

        product = productRepository.save(new Product(
                seller,
                "SKU-RES-001",
                "Reservation Widget",
                "Widget for reservation tests",
                "Electronics",
                new BigDecimal("49.99"),
                null
        ));

        // Initialize inventory: 100 on-hand
        inventoryService.initializeInventory(seller.getId(), product.getId(), new InitializeInventoryRequest(100));

        // Create DRAFT → activate campaign with per-customer limit of 3, requesting 50 units
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Flash Sale Test", "Test campaign",
                new BigDecimal("19.99"), 50, 3,
                "idem-key-activation-001",
                NOW_MINUS_1H,
                NOW_PLUS_24H
        );
        activeCampaign = campaignService.activateCampaign(seller.getId(), draft.getId());
    }

    // =========================================================================
    // HELPER: build a fresh campaign in ACTIVE state with given params
    // =========================================================================

    private FlashSaleCampaign createActiveCampaign(String idempotencyKey, int requestedQty, int perCustomerLimit,
                                                    Instant startsAt, Instant endsAt) {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Campaign " + idempotencyKey, null,
                new BigDecimal("9.99"), requestedQty, perCustomerLimit,
                idempotencyKey, startsAt, endsAt
        );
        return campaignService.activateCampaign(seller.getId(), draft.getId());
    }

    // =========================================================================
    // CREATE RESERVATION — HAPPY PATHS
    // =========================================================================

    @Test
    @DisplayName("createReservation — creates PENDING reservation and updates campaign+counter")
    void createReservation_success() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "res-key-001"
        );

        assertThat(reservation.getId()).isNotNull();
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(reservation.getQuantity()).isEqualTo(2);
        assertThat(reservation.getIdempotencyKey()).isEqualTo("res-key-001");
        assertThat(reservation.getExpiresAt()).isAfter(Instant.now());
        assertThat(reservation.getCampaign().getId()).isEqualTo(activeCampaign.getId());
        assertThat(reservation.getCustomer().getId()).isEqualTo(customer1.getId());

        // Verify campaign pendingQuantity incremented
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(2);
        assertThat(refreshed.getAllocatedRemainingQuantity()).isEqualTo(50); // unchanged until confirm

        // Verify customer counter created
        Optional<FlashSaleCustomerCounter> counter =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        assertThat(counter).isPresent();
        assertThat(counter.get().getReservedQuantity()).isEqualTo(2);
    }

    @Test
    @DisplayName("createReservation — custom TTL is applied to expiresAt")
    void createReservation_customTtl() {
        Duration ttl = Duration.ofMinutes(5);
        Instant before = Instant.now();
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "res-key-ttl", ttl
        );
        Instant after = Instant.now();

        assertThat(reservation.getExpiresAt()).isAfter(before.plus(ttl).minusSeconds(2));
        assertThat(reservation.getExpiresAt()).isBefore(after.plus(ttl).plusSeconds(2));
    }

    @Test
    @DisplayName("createReservation — idempotent retry returns same reservation")
    void createReservation_idempotentRetry_returnsSame() {
        FlashSaleReservation first = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "res-key-idem"
        );

        FlashSaleReservation second = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "res-key-idem"
        );

        assertThat(second.getId()).isEqualTo(first.getId());

        // Campaign counter must not have doubled
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(1);

        Optional<FlashSaleCustomerCounter> counter =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        assertThat(counter.get().getReservedQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("createReservation — multiple customers can reserve independently")
    void createReservation_multipleCustomers() {
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 2, "res-key-c1");
        reservationService.createReservation(customer2.getId(), activeCampaign.getId(), 3, "res-key-c2");

        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(5);

        Optional<FlashSaleCustomerCounter> c1 =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        Optional<FlashSaleCustomerCounter> c2 =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer2.getId());

        assertThat(c1.get().getReservedQuantity()).isEqualTo(2);
        assertThat(c2.get().getReservedQuantity()).isEqualTo(3);
    }

    // =========================================================================
    // CREATE RESERVATION — ERROR PATHS
    // =========================================================================

    @Test
    @DisplayName("createReservation — rejects quantity < 1")
    void createReservation_invalidQuantity() {
        assertThrows(InvalidReservationQuantityException.class, () ->
                reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 0, "key-q0")
        );
    }

    @Test
    @DisplayName("createReservation — rejects null customerId")
    void createReservation_nullCustomerId() {
        assertThrows(NullPointerException.class, () ->
                reservationService.createReservation(null, activeCampaign.getId(), 1, "key-null")
        );
    }

    @Test
    @DisplayName("createReservation — rejects unknown customer")
    void createReservation_unknownCustomer() {
        assertThrows(CustomerNotEligibleException.class, () ->
                reservationService.createReservation(UUID.randomUUID(), activeCampaign.getId(), 1, "key-unk")
        );
    }

    @Test
    @DisplayName("createReservation — rejects seller trying to reserve")
    void createReservation_sellerNotEligible() {
        assertThrows(CustomerNotEligibleException.class, () ->
                reservationService.createReservation(seller.getId(), activeCampaign.getId(), 1, "key-seller")
        );
    }

    @Test
    @DisplayName("createReservation — rejects campaign in DRAFT status")
    void createReservation_draftCampaign() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(), "Draft Campaign", null,
                new BigDecimal("5.00"), 10, 1,
                "idem-draft-only", NOW_MINUS_1H, NOW_PLUS_24H
        );

        assertThrows(InvalidCampaignStateException.class, () ->
                reservationService.createReservation(customer1.getId(), draft.getId(), 1, "key-draft")
        );
    }

    @Test
    @DisplayName("createReservation — rejects if campaign has not started yet")
    void createReservation_campaignNotStarted() {
        // Need a separate product+inventory for this campaign since existing inventory may be exhausted
        Product product2 = productRepository.save(new Product(
                seller, "SKU-FUTURE-001", "Future Product", null, "Electronics",
                new BigDecimal("5.00"), null
        ));
        inventoryService.initializeInventory(seller.getId(), product2.getId(), new InitializeInventoryRequest(50));

        Instant futureStart = Instant.now().plus(2, ChronoUnit.HOURS);
        Instant futureEnd = Instant.now().plus(26, ChronoUnit.HOURS);
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product2.getId(), "Future Campaign", null,
                new BigDecimal("5.00"), 10, 2, "idem-future-001", futureStart, futureEnd
        );
        FlashSaleCampaign futureCampaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        assertThrows(InvalidCampaignTimeWindowException.class, () ->
                reservationService.createReservation(customer1.getId(), futureCampaign.getId(), 1, "key-future")
        );
    }

    @Test
    @DisplayName("createReservation — rejects when per-customer limit would be exceeded")
    void createReservation_perCustomerLimitExceeded() {
        // per-customer limit is 3; reserve 3 first
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 3, "key-limit-1");

        // Now try to reserve 1 more — should fail (3 + 1 > 3)
        assertThrows(CustomerPurchaseLimitExceededException.class, () ->
                reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 1, "key-limit-2")
        );
    }

    @Test
    @DisplayName("createReservation — rejects when campaign stock is insufficient")
    void createReservation_insufficientStock() {
        // Campaign has 50 units, per-customer limit 3
        // Fill up all available stock: each customer reserves 3
        // 50 / 3 = 16 customers with 2 leftover → 16 * 3 = 48; last 2 reserved
        int perLimit = 3;
        int available = 50;
        int filled = 0;
        int idx = 0;
        while (filled + perLimit <= available) {
            UserAccount c = userAccountRepository.save(new UserAccount(
                    "bulk-customer-" + idx + "@test.io",
                    passwordEncoder.encode("Password1!"),
                    "Bulk Customer " + idx,
                    UserRole.CUSTOMER
            ));
            reservationService.createReservation(c.getId(), activeCampaign.getId(), perLimit, "bulk-key-" + idx);
            filled += perLimit;
            idx++;
        }
        // Fill remaining 2
        int remaining = available - filled;
        if (remaining > 0) {
            UserAccount last = userAccountRepository.save(new UserAccount(
                    "bulk-last@test.io", passwordEncoder.encode("Password1!"),
                    "Bulk Last", UserRole.CUSTOMER
            ));
            reservationService.createReservation(last.getId(), activeCampaign.getId(), remaining, "bulk-last-key");
        }

        // Now any additional reservation should fail
        assertThrows(InsufficientCampaignStockException.class, () ->
                reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 1, "key-overflow")
        );
    }

    @Test
    @DisplayName("createReservation — rejects conflicting idempotency key with different params")
    void createReservation_conflictingIdempotencyKey() {
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 1, "key-conflict");

        // Same key but different quantity → conflict
        assertThrows(ConflictingIdempotencyKeyException.class, () ->
                reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 2, "key-conflict")
        );
    }

    // =========================================================================
    // CONFIRM RESERVATION — HAPPY PATHS
    // =========================================================================

    @Test
    @DisplayName("confirmReservation — transitions PENDING to CONFIRMED and updates accounting")
    void confirmReservation_success() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "confirm-key-001"
        );

        FlashSaleReservation confirmed = reservationService.confirmReservation(
                customer1.getId(), reservation.getId()
        );

        assertThat(confirmed.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);

        // Accounting: pendingQty -= 2, allocatedRemaining -= 2, soldQty += 2
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
        assertThat(refreshed.getAllocatedRemainingQuantity()).isEqualTo(48);
        assertThat(refreshed.getSoldQuantity()).isEqualTo(2);

        // Customer counter stays at 2 (confirmed purchases count toward limit)
        Optional<FlashSaleCustomerCounter> counter =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        assertThat(counter.get().getReservedQuantity()).isEqualTo(2);

        // Accounting invariant: allocatedRemaining + sold + released = allocatedTotal
        assertThat(refreshed.getAllocatedRemainingQuantity()
                + refreshed.getSoldQuantity()
                + refreshed.getReleasedQuantity()).isEqualTo(refreshed.getAllocatedTotalQuantity());
    }

    @Test
    @DisplayName("confirmReservation — idempotent: re-confirming already CONFIRMED returns same")
    void confirmReservation_idempotent() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "confirm-key-idem"
        );
        FlashSaleReservation confirmed1 = reservationService.confirmReservation(customer1.getId(), reservation.getId());
        FlashSaleReservation confirmed2 = reservationService.confirmReservation(customer1.getId(), reservation.getId());

        assertThat(confirmed2.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        // Campaign accounting only subtracted once
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getSoldQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("confirmReservation — allows null customerId (admin/system confirm)")
    void confirmReservation_nullCustomerId_allowed() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "confirm-key-sys"
        );
        FlashSaleReservation confirmed = reservationService.confirmReservation(null, reservation.getId());
        assertThat(confirmed.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    // =========================================================================
    // CONFIRM RESERVATION — ERROR PATHS
    // =========================================================================

    @Test
    @DisplayName("confirmReservation — rejects confirmation by wrong customer")
    void confirmReservation_wrongCustomer() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "confirm-key-wrong"
        );

        assertThrows(AccessDeniedException.class, () ->
                reservationService.confirmReservation(customer2.getId(), reservation.getId())
        );
    }

    @Test
    @DisplayName("confirmReservation — rejects CANCELLED reservation")
    void confirmReservation_cancelledReservation() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "confirm-key-after-cancel"
        );
        reservationService.cancelReservation(customer1.getId(), reservation.getId());

        assertThrows(InvalidReservationStateException.class, () ->
                reservationService.confirmReservation(customer1.getId(), reservation.getId())
        );
    }

    @Test
    @DisplayName("confirmReservation — expires and throws when reservation TTL has passed")
    void confirmReservation_expired() {
        // Create a reservation with 1-millisecond TTL so it expires immediately
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "confirm-key-expired",
                Duration.ofMillis(1)
        );
        // Wait for expiry
        try { Thread.sleep(50); } catch (InterruptedException ignored) {}

        assertThrows(ReservationExpiredException.class, () ->
                reservationService.confirmReservation(customer1.getId(), reservation.getId())
        );

        // Should have expired inline: pendingQty released, counter decremented
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);

        Optional<FlashSaleCustomerCounter> counter =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        assertThat(counter.map(FlashSaleCustomerCounter::getReservedQuantity).orElse(0)).isEqualTo(0);
    }

    @Test
    @DisplayName("confirmReservation — unknown reservationId throws ReservationNotFoundException")
    void confirmReservation_notFound() {
        assertThrows(ReservationNotFoundException.class, () ->
                reservationService.confirmReservation(customer1.getId(), UUID.randomUUID())
        );
    }

    // =========================================================================
    // CANCEL RESERVATION — HAPPY PATHS
    // =========================================================================

    @Test
    @DisplayName("cancelReservation — transitions PENDING to CANCELLED and restores counter")
    void cancelReservation_success() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "cancel-key-001"
        );

        FlashSaleReservation cancelled = reservationService.cancelReservation(
                customer1.getId(), reservation.getId()
        );

        assertThat(cancelled.getStatus()).isEqualTo(ReservationStatus.CANCELLED);

        // Accounting: pendingQty restored to 0
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
        assertThat(refreshed.getAllocatedRemainingQuantity()).isEqualTo(50); // no change to allocated
        assertThat(refreshed.getSoldQuantity()).isEqualTo(0);

        // Customer counter decremented back to 0
        Optional<FlashSaleCustomerCounter> counter =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        assertThat(counter.map(FlashSaleCustomerCounter::getReservedQuantity).orElse(0)).isEqualTo(0);
    }

    @Test
    @DisplayName("cancelReservation — customer can re-reserve up to limit after cancellation")
    void cancelReservation_allowsRereservation() {
        // Reserve 3 (at limit)
        FlashSaleReservation r1 = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 3, "cancel-reres-001"
        );
        // Cancel
        reservationService.cancelReservation(customer1.getId(), r1.getId());

        // Should now be able to reserve again (counter was decremented)
        FlashSaleReservation r2 = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "cancel-reres-002"
        );
        assertThat(r2.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(r2.getQuantity()).isEqualTo(2);
    }

    @Test
    @DisplayName("cancelReservation — idempotent: re-cancelling CANCELLED returns same")
    void cancelReservation_idempotent() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "cancel-key-idem"
        );
        FlashSaleReservation c1 = reservationService.cancelReservation(customer1.getId(), reservation.getId());
        FlashSaleReservation c2 = reservationService.cancelReservation(customer1.getId(), reservation.getId());

        assertThat(c2.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
    }

    // =========================================================================
    // CANCEL RESERVATION — ERROR PATHS
    // =========================================================================

    @Test
    @DisplayName("cancelReservation — rejects by wrong customer")
    void cancelReservation_wrongCustomer() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "cancel-wrong-key"
        );
        assertThrows(AccessDeniedException.class, () ->
                reservationService.cancelReservation(customer2.getId(), reservation.getId())
        );
    }

    @Test
    @DisplayName("cancelReservation — rejects CONFIRMED reservation")
    void cancelReservation_confirmed() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "cancel-confirmed-key"
        );
        reservationService.confirmReservation(customer1.getId(), reservation.getId());

        assertThrows(InvalidReservationStateException.class, () ->
                reservationService.cancelReservation(customer1.getId(), reservation.getId())
        );
    }

    // =========================================================================
    // EXPIRE RESERVATION
    // =========================================================================

    @Test
    @DisplayName("expireReservation — transitions PENDING to EXPIRED and restores counter")
    void expireReservation_success() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "expire-key-001",
                Duration.ofMillis(1)
        );
        try { Thread.sleep(50); } catch (InterruptedException ignored) {}

        FlashSaleReservation expired = reservationService.expireReservation(reservation.getId());

        assertThat(expired.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);

        Optional<FlashSaleCustomerCounter> counter =
                counterRepository.findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customer1.getId());
        assertThat(counter.map(FlashSaleCustomerCounter::getReservedQuantity).orElse(0)).isEqualTo(0);
    }

    @Test
    @DisplayName("expireReservation — idempotent: already EXPIRED returns same")
    void expireReservation_idempotent() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "expire-key-idem",
                Duration.ofMillis(1)
        );
        try { Thread.sleep(50); } catch (InterruptedException ignored) {}

        reservationService.expireReservation(reservation.getId());
        FlashSaleReservation e2 = reservationService.expireReservation(reservation.getId());
        assertThat(e2.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("expireReservation — rejects if reservation has not yet expired")
    void expireReservation_notExpiredYet() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "expire-key-early"
        );

        assertThrows(InvalidReservationStateException.class, () ->
                reservationService.expireReservation(reservation.getId())
        );
    }

    @Test
    @DisplayName("expireReservation — rejects CONFIRMED reservation")
    void expireReservation_confirmed() {
        FlashSaleReservation reservation = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "expire-key-confirmed"
        );

        // Confirm while active and valid
        reservationService.confirmReservation(null, reservation.getId());

        // Even if expiresAt has passed, expireReservation must reject a CONFIRMED reservation
        reservation.setExpiresAt(Instant.now().minusSeconds(60));
        reservationRepository.saveAndFlush(reservation);

        assertThrows(InvalidReservationStateException.class, () ->
                reservationService.expireReservation(reservation.getId())
        );
    }

    // =========================================================================
    // BULK EXPIRATION
    // =========================================================================

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("expirePendingReservations — expires all past-due PENDING reservations")
    void expirePendingReservations_success() {
        try {
            // Create 2 short-TTL reservations (committed outside test transaction so REQUIRES_NEW sees them)
            FlashSaleReservation r1 = reservationService.createReservation(
                    customer1.getId(), activeCampaign.getId(), 1, "bulk-expire-001", Duration.ofMillis(1)
            );
            FlashSaleReservation r2 = reservationService.createReservation(
                    customer2.getId(), activeCampaign.getId(), 1, "bulk-expire-002", Duration.ofMillis(1)
            );
            try { Thread.sleep(50); } catch (InterruptedException ignored) {}

            int count = reservationService.expirePendingReservations(Instant.now());
            assertThat(count).isEqualTo(2);

            assertThat(reservationRepository.findById(r1.getId()).get().getStatus()).isEqualTo(ReservationStatus.EXPIRED);
            assertThat(reservationRepository.findById(r2.getId()).get().getStatus()).isEqualTo(ReservationStatus.EXPIRED);

            FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
            assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
        } finally {
            reservationRepository.deleteAll();
            counterRepository.deleteAll();
            campaignRepository.deleteAll();
            inventoryRepository.deleteAll();
            productRepository.deleteAll();
            userAccountRepository.deleteAll();
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("expirePendingReservations — skips non-expired and non-PENDING reservations")
    void expirePendingReservations_skipsNonExpiredAndNonPending() {
        try {
            // Active reservation (not expired)
            reservationService.createReservation(
                    customer1.getId(), activeCampaign.getId(), 1, "bulk-skip-active"
            );
            // Confirmed reservation
            FlashSaleReservation toConfirm = reservationService.createReservation(
                    customer2.getId(), activeCampaign.getId(), 1, "bulk-skip-confirmed"
            );
            reservationService.confirmReservation(null, toConfirm.getId());
            // Reload from DB to get the CONFIRMED state — the local object is stale.
            FlashSaleReservation confirmedFresh = reservationRepository.findById(toConfirm.getId()).orElseThrow();
            confirmedFresh.setExpiresAt(Instant.now().minusSeconds(60));
            reservationRepository.saveAndFlush(confirmedFresh);

            int count = reservationService.expirePendingReservations(Instant.now());
            assertThat(count).isEqualTo(0); // confirmed skips InvalidReservationStateException
        } finally {
            reservationRepository.deleteAll();
            counterRepository.deleteAll();
            campaignRepository.deleteAll();
            inventoryRepository.deleteAll();
            productRepository.deleteAll();
            userAccountRepository.deleteAll();
        }
    }

    // =========================================================================
    // READ-ONLY QUERIES
    // =========================================================================

    @Test
    @DisplayName("getReservation — returns reservation by id")
    void getReservation_found() {
        FlashSaleReservation created = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "get-key-001"
        );
        FlashSaleReservation fetched = reservationService.getReservation(created.getId());
        assertThat(fetched.getId()).isEqualTo(created.getId());
    }

    @Test
    @DisplayName("getReservation — throws when not found")
    void getReservation_notFound() {
        assertThrows(ReservationNotFoundException.class, () ->
                reservationService.getReservation(UUID.randomUUID())
        );
    }

    @Test
    @DisplayName("getCustomerReservation — allows owner to read their reservation")
    void getCustomerReservation_allowed() {
        FlashSaleReservation created = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "get-cust-key-001"
        );
        FlashSaleReservation fetched = reservationService.getCustomerReservation(customer1.getId(), created.getId());
        assertThat(fetched.getId()).isEqualTo(created.getId());
    }

    @Test
    @DisplayName("getCustomerReservation — rejects access by another customer")
    void getCustomerReservation_wrongCustomer() {
        FlashSaleReservation created = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "get-cust-wrong-key"
        );
        assertThrows(AccessDeniedException.class, () ->
                reservationService.getCustomerReservation(customer2.getId(), created.getId())
        );
    }

    @Test
    @DisplayName("getCustomerReservations — returns all reservations for a customer")
    void getCustomerReservations_success() {
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 1, "list-key-001");
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 1, "list-key-002");

        List<FlashSaleReservation> results = reservationService.getCustomerReservations(customer1.getId());
        assertThat(results).hasSize(2);
        assertThat(results).allMatch(r -> r.getCustomer().getId().equals(customer1.getId()));
    }

    @Test
    @DisplayName("getCampaignReservations — returns all reservations for a campaign")
    void getCampaignReservations_success() {
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 1, "camp-list-key-001");
        reservationService.createReservation(customer2.getId(), activeCampaign.getId(), 1, "camp-list-key-002");

        List<FlashSaleReservation> results = reservationService.getCampaignReservations(activeCampaign.getId());
        assertThat(results).hasSize(2);
    }

    @Test
    @DisplayName("getCustomerCounter — returns counter for customer-campaign pair")
    void getCustomerCounter_success() {
        reservationService.createReservation(customer1.getId(), activeCampaign.getId(), 2, "counter-key-001");

        Optional<FlashSaleCustomerCounter> counter =
                reservationService.getCustomerCounter(activeCampaign.getId(), customer1.getId());
        assertThat(counter).isPresent();
        assertThat(counter.get().getReservedQuantity()).isEqualTo(2);
    }

    @Test
    @DisplayName("getCustomerCounter — returns empty for non-existent pair")
    void getCustomerCounter_notFound() {
        Optional<FlashSaleCustomerCounter> counter =
                reservationService.getCustomerCounter(activeCampaign.getId(), customer1.getId());
        assertThat(counter).isEmpty();
    }

    // =========================================================================
    // ACCOUNTING INVARIANT ASSERTIONS
    // =========================================================================

    @Test
    @DisplayName("accounting invariant holds through create → confirm lifecycle")
    void accountingInvariant_createConfirm() {
        FlashSaleReservation r = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 3, "invariant-key-001"
        );

        FlashSaleCampaign afterCreate = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertAccountingInvariant(afterCreate);

        reservationService.confirmReservation(customer1.getId(), r.getId());

        FlashSaleCampaign afterConfirm = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertAccountingInvariant(afterConfirm);
        assertThat(afterConfirm.getPendingQuantity()).isLessThanOrEqualTo(afterConfirm.getAllocatedRemainingQuantity());
    }

    @Test
    @DisplayName("accounting invariant holds through create → cancel lifecycle")
    void accountingInvariant_createCancel() {
        FlashSaleReservation r = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 2, "invariant-key-002"
        );

        reservationService.cancelReservation(customer1.getId(), r.getId());

        FlashSaleCampaign afterCancel = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertAccountingInvariant(afterCancel);
        assertThat(afterCancel.getPendingQuantity()).isEqualTo(0);
        assertThat(afterCancel.getAllocatedRemainingQuantity()).isEqualTo(50);
    }

    @Test
    @DisplayName("accounting invariant holds through create → expire lifecycle")
    void accountingInvariant_createExpire() {
        FlashSaleReservation r = reservationService.createReservation(
                customer1.getId(), activeCampaign.getId(), 1, "invariant-key-003",
                Duration.ofMillis(1)
        );
        try { Thread.sleep(50); } catch (InterruptedException ignored) {}

        reservationService.expireReservation(r.getId());

        FlashSaleCampaign afterExpire = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertAccountingInvariant(afterExpire);
        assertThat(afterExpire.getPendingQuantity()).isEqualTo(0);
    }

    private void assertAccountingInvariant(FlashSaleCampaign c) {
        int lhs = c.getAllocatedRemainingQuantity() + c.getSoldQuantity() + c.getReleasedQuantity();
        assertThat(lhs)
                .as("accounting invariant: allocatedRemaining(%d) + sold(%d) + released(%d) must equal allocatedTotal(%d)",
                        c.getAllocatedRemainingQuantity(), c.getSoldQuantity(), c.getReleasedQuantity(), c.getAllocatedTotalQuantity())
                .isEqualTo(c.getAllocatedTotalQuantity());
        assertThat(c.getPendingQuantity())
                .as("pending(%d) must be <= allocatedRemaining(%d)",
                        c.getPendingQuantity(), c.getAllocatedRemainingQuantity())
                .isLessThanOrEqualTo(c.getAllocatedRemainingQuantity());
    }
}
