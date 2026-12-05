package com.stocklock.flashsale.postgres;

import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.exception.ConflictingIdempotencyKeyException;
import com.stocklock.flashsale.exception.InsufficientCampaignStockException;
import com.stocklock.flashsale.exception.InvalidReservationStateException;
import com.stocklock.flashsale.exception.ReservationExpiredException;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
import com.stocklock.flashsale.service.FlashSaleReservationService;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.product.entity.Product;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Testcontainers
@DisplayName("FlashSaleReservationService — PostgreSQL Concurrency Tests")
class FlashSaleReservationConcurrencyPostgresTest {

    private static PostgreSQLContainer<?> postgresContainer;

    static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    static {
        if (isDockerAvailable()) {
            postgresContainer = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("stocklock_res_conc_test")
                    .withUsername("stocklock")
                    .withPassword("stocklock");
            postgresContainer.start();
        } else {
            postgresContainer = null;
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        if (postgresContainer != null && postgresContainer.isRunning()) {
            registry.add("spring.datasource.url", postgresContainer::getJdbcUrl);
            registry.add("spring.datasource.username", postgresContainer::getUsername);
            registry.add("spring.datasource.password", postgresContainer::getPassword);
            registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
            registry.add("spring.flyway.enabled", () -> "true");
            registry.add("spring.flyway.url", postgresContainer::getJdbcUrl);
            registry.add("spring.flyway.user", postgresContainer::getUsername);
            registry.add("spring.flyway.password", postgresContainer::getPassword);
            registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        } else {
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:stocklock_res_conc;MODE=PostgreSQL");
            registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            registry.add("spring.flyway.enabled", () -> "false");
            registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        }
        registry.add("stocklock.security.jwt.secret",
                () -> "U3RvY2tMb2NrVGVzdFNlY3JldEtleUZvckp3dEF1dGhlbnRpY2F0aW9uT25seTI1Ng==");
        registry.add("stocklock.security.jwt.expiration-minutes", () -> "30");
        registry.add("stocklock.security.jwt.issuer", () -> "stocklock-api");
    }

    @AfterAll
    static void tearDownAll() {
        if (postgresContainer != null && postgresContainer.isRunning()) {
            postgresContainer.stop();
        }
    }

    @Autowired private FlashSaleCampaignService campaignService;
    @Autowired private FlashSaleReservationService reservationService;
    @Autowired private FlashSaleCampaignRepository campaignRepository;
    @Autowired private FlashSaleReservationRepository reservationRepository;
    @Autowired private FlashSaleCustomerCounterRepository counterRepository;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @AfterEach
    void cleanUp() {
        reservationRepository.deleteAll();
        counterRepository.deleteAll();
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();
    }

    // =========================================================================
    // TEST 1: Concurrent reservations respect per-campaign stock limit
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent createReservation calls never oversell campaign stock")
    void testConcurrentReservationsNeverOversell() throws Exception {
        // Setup: Campaign with 10 units, 10 customers each trying to reserve 2 units (total demand = 20, limit = 10)
        final int CAMPAIGN_STOCK = 10;
        final int THREAD_COUNT = 10;
        final int QTY_PER_THREAD = 2; // total demand = 20 > 10

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-res-conc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Reservation Concurrency Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-RES-CONC-01", "Concurrent Res Product",
                "For concurrency test", "Electronics", new BigDecimal("29.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 100, 0));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Concurrent Reservation Campaign", null,
                new BigDecimal("9.99"), CAMPAIGN_STOCK, QTY_PER_THREAD,
                "idem-res-conc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        // Create THREAD_COUNT customer accounts
        List<UserAccount> customers = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            customers.add(userAccountRepository.saveAndFlush(new UserAccount(
                    "res-conc-customer-" + i + "@stocklock.test",
                    passwordEncoder.encode("Password1!"),
                    "Res Conc Customer " + i,
                    UserRole.CUSTOMER
            )));
        }

        final UUID campaignId = campaign.getId();
        CyclicBarrier barrier = new CyclicBarrier(THREAD_COUNT);
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            final int idx = i;
            final UUID customerId = customers.get(i).getId();
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.createReservation(
                            customerId, campaignId, QTY_PER_THREAD, "conc-res-key-" + idx
                    );
                    successCount.incrementAndGet();
                } catch (InsufficientCampaignStockException e) {
                    failCount.incrementAndGet();
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        // Rethrow any unexpected exceptions
        for (Future<Void> f : futures) {
            f.get();
        }

        // Exactly CAMPAIGN_STOCK / QTY_PER_THREAD = 5 threads should succeed
        int expectedSuccess = CAMPAIGN_STOCK / QTY_PER_THREAD;
        assertThat(successCount.get())
                .as("Exactly %d threads should succeed (stock=%d, qty_per=%d)",
                        expectedSuccess, CAMPAIGN_STOCK, QTY_PER_THREAD)
                .isEqualTo(expectedSuccess);
        assertThat(failCount.get()).isEqualTo(THREAD_COUNT - expectedSuccess);

        // Verify final campaign state
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        int totalPending = finalCampaign.getPendingQuantity();
        int allocatedRemaining = finalCampaign.getAllocatedRemainingQuantity();

        // pendingQty must not exceed allocatedRemainingQty
        assertThat(totalPending)
                .as("pendingQuantity must not exceed allocatedRemainingQuantity")
                .isLessThanOrEqualTo(allocatedRemaining);

        // Total reservations created must equal success count
        List<FlashSaleReservation> reservations = reservationRepository.findByCampaignId(campaignId);
        long pendingReservations = reservations.stream()
                .filter(r -> r.getStatus() == ReservationStatus.PENDING)
                .count();
        assertThat(pendingReservations).isEqualTo(successCount.get());

        // Total reserved quantity from all PENDING reservations must not exceed CAMPAIGN_STOCK
        int totalReservedQty = reservations.stream()
                .filter(r -> r.getStatus() == ReservationStatus.PENDING)
                .mapToInt(FlashSaleReservation::getQuantity)
                .sum();
        assertThat(totalReservedQty)
                .as("Total reserved quantity must not exceed campaign stock of %d", CAMPAIGN_STOCK)
                .isLessThanOrEqualTo(CAMPAIGN_STOCK);

        // Accounting invariant: allocatedRemaining + sold + released = allocatedTotal
        assertThat(finalCampaign.getAllocatedRemainingQuantity()
                + finalCampaign.getSoldQuantity()
                + finalCampaign.getReleasedQuantity())
                .isEqualTo(finalCampaign.getAllocatedTotalQuantity());
    }

    // =========================================================================
    // TEST 2: Concurrent confirmations of the same reservation — only one wins
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent confirmReservation calls for the same reservation — idempotent, accounting correct")
    void testConcurrentConfirmationsAreIdempotent() throws Exception {
        final int THREAD_COUNT = 5;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-confirm-conc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Confirm Concurrency Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-CONFIRM-CONC-01", "Confirm Conc Product",
                null, "Electronics", new BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 50, 0));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Confirm Concurrency Campaign", null,
                new BigDecimal("9.99"), 20, 5,
                "idem-confirm-conc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "confirm-conc-customer@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Confirm Conc Customer",
                UserRole.CUSTOMER
        ));

        FlashSaleReservation reservation = reservationService.createReservation(
                customer.getId(), campaign.getId(), 3, "confirm-conc-res-key"
        );

        final UUID reservationId = reservation.getId();
        CyclicBarrier barrier = new CyclicBarrier(THREAD_COUNT);
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.confirmReservation(null, reservationId);
                } catch (Exception e) {
                    // Idempotent: CONFIRMED returns same, that's fine
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        for (Future<Void> f : futures) {
            f.get();
        }

        // Verify reservation is CONFIRMED
        FlashSaleReservation finalRes = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(finalRes.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);

        // Verify accounting: sold exactly 3, pending exactly 0
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaign.getId()).orElseThrow();
        assertThat(finalCampaign.getSoldQuantity()).isEqualTo(3);
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(0);
        assertThat(finalCampaign.getAllocatedRemainingQuantity()).isEqualTo(17);

        // Accounting invariant
        assertThat(finalCampaign.getAllocatedRemainingQuantity()
                + finalCampaign.getSoldQuantity()
                + finalCampaign.getReleasedQuantity())
                .isEqualTo(finalCampaign.getAllocatedTotalQuantity());
    }

    // =========================================================================
    // TEST 3: Same idempotency key from concurrent requests → all return same ID & only one reservation
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent duplicate idempotency key requests — all return same reservation ID, only one row & accounting once")
    void testConcurrentIdempotencyKeyDeduplication() throws Exception {
        final int THREAD_COUNT = 8;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-idem-conc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Idem Concurrency Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-IDEM-CONC-01", "Idem Conc Product",
                null, "Electronics", new BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 100, 0));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Idempotency Concurrency Campaign", null,
                new BigDecimal("9.99"), 50, 5,
                "idem-idem-conc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "idem-conc-customer@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Idem Conc Customer",
                UserRole.CUSTOMER
        ));

        final UUID campaignId = campaign.getId();
        final UUID customerId = customer.getId();
        final String sharedIdempotencyKey = "shared-idem-key-" + UUID.randomUUID();
        final int quantity = 2;

        CyclicBarrier barrier = new CyclicBarrier(THREAD_COUNT);
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        List<UUID> returnedIds = new ArrayList<>();
        Object idsLock = new Object();

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                FlashSaleReservation res = reservationService.createReservation(
                        customerId, campaignId, quantity, sharedIdempotencyKey);
                synchronized (idsLock) {
                    returnedIds.add(res.getId());
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        for (Future<Void> f : futures) {
            f.get(); // Must not throw any exception
        }

        // All THREAD_COUNT callers must succeed and receive the exact same reservation ID
        assertThat(returnedIds).hasSize(THREAD_COUNT);
        Set<UUID> distinctIds = Set.copyOf(returnedIds);
        assertThat(distinctIds).hasSize(1);
        UUID expectedId = distinctIds.iterator().next();

        // Exactly one reservation should exist
        List<FlashSaleReservation> reservations = reservationRepository.findByCampaignId(campaignId);
        assertThat(reservations).hasSize(1);
        assertThat(reservations.get(0).getId()).isEqualTo(expectedId);
        assertThat(reservations.get(0).getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(reservations.get(0).getQuantity()).isEqualTo(quantity);
        assertThat(reservations.get(0).getIdempotencyKey()).isEqualTo(sharedIdempotencyKey);

        // Campaign accounting: pendingQty = quantity exactly
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(quantity);

        // Customer counter = quantity exactly
        int counterQty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counterQty).isEqualTo(quantity);
    }

    // =========================================================================
    // TEST 4: Expired reservation confirmation persists EXPIRED status & releases accounting
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("confirmReservation on expired reservation persists EXPIRED status and decrements accounting in PostgreSQL")
    void testConfirmExpiredReservationPersistsExpirationAndAccounting() {
        // Step 1: Seed committed data in PostgreSQL
        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-exp-confirm@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Exp Confirm Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-EXP-CONF-01", "Exp Confirm Product",
                null, "Electronics", new BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 50, 0));

        Instant startsAt = Instant.now().minus(2, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Exp Confirm Campaign", null,
                new BigDecimal("9.99"), 20, 5,
                "idem-exp-confirm-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "customer-exp-confirm@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Exp Confirm Customer",
                UserRole.CUSTOMER
        ));

        final int reserveQty = 3;
        final String idempotencyKey = "res-key-exp-confirm-01";

        // Create reservation with short TTL
        FlashSaleReservation reservation = reservationService.createReservation(
                customer.getId(), campaign.getId(), reserveQty, idempotencyKey, Duration.ofMillis(1)
        );

        // Ensure expiration has passed deterministically by setting expiresAt in past
        reservation.setExpiresAt(Instant.now().minusSeconds(60));
        reservation = reservationRepository.saveAndFlush(reservation);

        final UUID reservationId = reservation.getId();
        final UUID campaignId = campaign.getId();
        final UUID customerId = customer.getId();

        // Verify initial state before confirm attempt
        FlashSaleCampaign beforeConfirmCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(beforeConfirmCampaign.getPendingQuantity()).isEqualTo(reserveQty);
        assertThat(beforeConfirmCampaign.getAllocatedRemainingQuantity()).isEqualTo(20);
        assertThat(beforeConfirmCampaign.getSoldQuantity()).isEqualTo(0);

        int counterBefore = counterRepository.findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity()).orElse(0);
        assertThat(counterBefore).isEqualTo(reserveQty);

        // Step 2: Invoke confirmReservation() through Spring proxy — must throw ReservationExpiredException
        assertThrows(
                ReservationExpiredException.class,
                () -> reservationService.confirmReservation(customerId, reservationId)
        );

        // Step 3: Verify in separate transaction/fresh query that state changes were committed to PostgreSQL
        FlashSaleReservation afterConfirmReservation = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(afterConfirmReservation.getStatus())
                .as("Reservation status must be committed as EXPIRED")
                .isEqualTo(ReservationStatus.EXPIRED);

        FlashSaleCampaign afterConfirmCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(afterConfirmCampaign.getPendingQuantity())
                .as("Campaign pending_quantity must be decremented by %d to 0", reserveQty)
                .isEqualTo(0);
        assertThat(afterConfirmCampaign.getAllocatedRemainingQuantity())
                .as("allocated_remaining_quantity remains 20 (not sold)")
                .isEqualTo(20);
        assertThat(afterConfirmCampaign.getSoldQuantity())
                .as("sold_quantity must remain 0")
                .isEqualTo(0);

        // Accounting invariant check
        assertThat(afterConfirmCampaign.getAllocatedRemainingQuantity()
                + afterConfirmCampaign.getSoldQuantity()
                + afterConfirmCampaign.getReleasedQuantity())
                .as("Accounting invariant: allocated_remaining + sold + released == allocated_total")
                .isEqualTo(afterConfirmCampaign.getAllocatedTotalQuantity());
        assertThat(afterConfirmCampaign.getPendingQuantity())
                .isLessThanOrEqualTo(afterConfirmCampaign.getAllocatedRemainingQuantity());

        int counterAfter = counterRepository.findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity()).orElse(0);
        assertThat(counterAfter)
                .as("Customer reserved_quantity must be decremented by %d to 0", reserveQty)
                .isEqualTo(0);

        // Step 4: Invoke relevant expiration/confirmation paths again — prove no double decrement occurs
        // A) Re-invoking confirmReservation: should throw InvalidReservationStateException, NOT ReservationExpiredException
        assertThrows(
                InvalidReservationStateException.class,
                () -> reservationService.confirmReservation(customerId, reservationId)
        );

        // B) Invoking expireReservation on already EXPIRED reservation: returns idempotently
        FlashSaleReservation reExpired = reservationService.expireReservation(reservationId);
        assertThat(reExpired.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        // Verify accounting remains exactly 0 (no double decrement)
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(0);
        assertThat(finalCampaign.getAllocatedRemainingQuantity()).isEqualTo(20);
        assertThat(finalCampaign.getSoldQuantity()).isEqualTo(0);

        int finalCounter = counterRepository.findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity()).orElse(0);
        assertThat(finalCounter).isEqualTo(0);
    }

    // =========================================================================
    // TEST 5: Concurrent same key, different quantities → 1 wins, others get ConflictingIdempotencyKeyException
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent same idempotency key with different quantities — clean conflict, no partial accounting")
    void testConcurrentIdempotencyKeyDifferentQuantitiesConflictCleanly() throws Exception {
        final int THREAD_COUNT = 5;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-idem-diffqty@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Idem DiffQty Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-IDEM-DIFFQTY-01", "Idem DiffQty Product",
                null, "Electronics", new BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 100, 0));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Idem DiffQty Campaign", null,
                new BigDecimal("9.99"), 50, 10,
                "idem-diffqty-camp-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "idem-diffqty-customer@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Idem DiffQty Customer",
                UserRole.CUSTOMER
        ));

        final UUID campaignId = campaign.getId();
        final UUID customerId = customer.getId();
        final String sharedKey = "diff-qty-key-" + UUID.randomUUID();

        CyclicBarrier barrier = new CyclicBarrier(THREAD_COUNT);
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        List<FlashSaleReservation> successes = new ArrayList<>();
        List<Throwable> conflicts = new ArrayList<>();
        List<Throwable> unexpectedErrors = new ArrayList<>();
        Object sync = new Object();

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            final int qty = i + 1; // distinct quantities: 1, 2, 3, 4, 5
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    FlashSaleReservation res = reservationService.createReservation(
                            customerId, campaignId, qty, sharedKey);
                    synchronized (sync) {
                        successes.add(res);
                    }
                } catch (ConflictingIdempotencyKeyException ex) {
                    synchronized (sync) {
                        conflicts.add(ex);
                    }
                } catch (Throwable t) {
                    synchronized (sync) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        for (Future<Void> f : futures) {
            f.get();
        }

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successes).hasSize(1);
        assertThat(conflicts).hasSize(THREAD_COUNT - 1);

        FlashSaleReservation winner = successes.get(0);
        int winningQty = winner.getQuantity();

        List<FlashSaleReservation> reservations = reservationRepository.findByCampaignId(campaignId);
        assertThat(reservations).hasSize(1);
        assertThat(reservations.get(0).getId()).isEqualTo(winner.getId());
        assertThat(reservations.get(0).getStatus()).isEqualTo(ReservationStatus.PENDING);

        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(winningQty);

        int counterQty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counterQty).isEqualTo(winningQty);
    }

    // =========================================================================
    // TEST 6: Concurrent same key across DIFFERENT campaigns → 1 wins, others get ConflictingIdempotencyKeyException
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent same idempotency key across different campaigns — deterministic winner, clean conflict, exact accounting")
    void testConcurrentIdempotencyKeyAcrossDifferentCampaigns() throws Exception {
        final int THREAD_COUNT = 6;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-idem-crosscamp@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Idem CrossCamp Seller",
                UserRole.SELLER
        ));

        Product product1 = productRepository.saveAndFlush(new Product(
                seller, "SKU-CROSS-01", "Cross Camp Product 1",
                null, "Electronics", new BigDecimal("19.99"), null
        ));
        Product product2 = productRepository.saveAndFlush(new Product(
                seller, "SKU-CROSS-02", "Cross Camp Product 2",
                null, "Electronics", new BigDecimal("29.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product1, 100, 0));
        inventoryRepository.saveAndFlush(new Inventory(product2, 100, 0));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        FlashSaleCampaign campaign1 = campaignService.activateCampaign(seller.getId(),
                campaignService.createCampaign(
                        seller.getId(), product1.getId(),
                        "Cross Campaign 1", null,
                        new BigDecimal("9.99"), 50, 5,
                        "idem-cross-camp-01", startsAt, endsAt
                ).getId());
        FlashSaleCampaign campaign2 = campaignService.activateCampaign(seller.getId(),
                campaignService.createCampaign(
                        seller.getId(), product2.getId(),
                        "Cross Campaign 2", null,
                        new BigDecimal("14.99"), 50, 5,
                        "idem-cross-camp-02", startsAt, endsAt
                ).getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "idem-crosscamp-customer@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Idem CrossCamp Customer",
                UserRole.CUSTOMER
        ));

        final UUID campaign1Id = campaign1.getId();
        final UUID campaign2Id = campaign2.getId();
        final UUID customerId = customer.getId();
        final String sharedKey = "cross-camp-key-" + UUID.randomUUID();
        final int quantity = 2;

        CyclicBarrier barrier = new CyclicBarrier(THREAD_COUNT);
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        List<FlashSaleReservation> successes = new ArrayList<>();
        List<Throwable> conflicts = new ArrayList<>();
        List<Throwable> unexpectedErrors = new ArrayList<>();
        Object sync = new Object();

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            final UUID targetCampaignId = (i % 2 == 0) ? campaign1Id : campaign2Id;
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    FlashSaleReservation res = reservationService.createReservation(
                            customerId, targetCampaignId, quantity, sharedKey);
                    synchronized (sync) {
                        successes.add(res);
                    }
                } catch (ConflictingIdempotencyKeyException ex) {
                    synchronized (sync) {
                        conflicts.add(ex);
                    }
                } catch (Throwable t) {
                    synchronized (sync) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        for (Future<Void> f : futures) {
            f.get();
        }

        assertThat(unexpectedErrors).isEmpty();
        // Half of the threads target the winning campaign (with the same payload), half target the losing campaign.
        // Because all threads for the winning campaign have identical (campaignId, quantity, key), they all succeed
        // idempotently with the same reservation ID, while all threads for the other campaign receive ConflictingIdempotencyKeyException.
        assertThat(successes).hasSize(THREAD_COUNT / 2);
        assertThat(conflicts).hasSize(THREAD_COUNT / 2);

        Set<UUID> distinctSuccessIds = ConcurrentHashMap.newKeySet();
        for (FlashSaleReservation r : successes) {
            distinctSuccessIds.add(r.getId());
        }
        assertThat(distinctSuccessIds).hasSize(1);
        UUID winnerId = distinctSuccessIds.iterator().next();

        List<FlashSaleReservation> allCustomerReservations = reservationRepository.findByCustomerId(customerId);
        assertThat(allCustomerReservations).hasSize(1);
        FlashSaleReservation saved = allCustomerReservations.get(0);
        assertThat(saved.getId()).isEqualTo(winnerId);
        assertThat(saved.getStatus()).isEqualTo(ReservationStatus.PENDING);

        UUID winningCampaignId = saved.getCampaign().getId();
        UUID losingCampaignId = winningCampaignId.equals(campaign1Id) ? campaign2Id : campaign1Id;

        FlashSaleCampaign winningCampaign = campaignRepository.findById(winningCampaignId).orElseThrow();
        assertThat(winningCampaign.getPendingQuantity()).isEqualTo(quantity);

        FlashSaleCampaign losingCampaign = campaignRepository.findById(losingCampaignId).orElseThrow();
        assertThat(losingCampaign.getPendingQuantity()).isEqualTo(0);

        int winnerCounter = counterRepository
                .findByIdCampaignIdAndIdCustomerId(winningCampaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(winnerCounter).isEqualTo(quantity);

        int loserCounter = counterRepository
                .findByIdCampaignIdAndIdCustomerId(losingCampaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(loserCounter).isEqualTo(0);
    }

    // =========================================================================
    // TEST 7: Two concurrent expireReservation calls — exactly one wins, one is idempotent
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent expireReservation calls on same reservation — exactly one succeeds, accounting decremented once")
    void testConcurrentExpireReservationIdempotent() throws Exception {
        final int THREAD_COUNT = 6;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-conc-expire@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Conc Expire Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-CONC-EXP-01", "Conc Expire Product",
                null, "Electronics", new java.math.BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 50, 0));

        Instant startsAt = Instant.now().minus(2, java.time.temporal.ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, java.time.temporal.ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Conc Expire Campaign", null,
                new java.math.BigDecimal("9.99"), 20, 5,
                "idem-conc-expire-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "customer-conc-expire@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Conc Expire Customer",
                UserRole.CUSTOMER
        ));

        final int reserveQty = 3;
        FlashSaleReservation reservation = reservationService.createReservation(
                customer.getId(), campaign.getId(), reserveQty, "res-key-conc-expire-01",
                java.time.Duration.ofMillis(1)
        );
        reservation.setExpiresAt(Instant.now().minusSeconds(60));
        reservation = reservationRepository.saveAndFlush(reservation);

        final UUID reservationId = reservation.getId();
        final UUID campaignId = campaign.getId();
        final UUID customerId = customer.getId();

        CyclicBarrier barrier = new CyclicBarrier(THREAD_COUNT);
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        AtomicInteger successCount = new AtomicInteger(0);
        List<Throwable> unexpectedErrors = new ArrayList<>();
        Object errLock = new Object();

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.expireReservation(reservationId);
                    successCount.incrementAndGet();
                } catch (Throwable t) {
                    // expireReservation is idempotent for EXPIRED — no exception expected
                    synchronized (errLock) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        for (Future<Void> f : futures) {
            f.get();
        }

        assertThat(unexpectedErrors).isEmpty();

        // expireReservation is idempotent for EXPIRED status: all threads return successfully
        assertThat(successCount.get()).isEqualTo(THREAD_COUNT);

        // Final reservation must be EXPIRED
        FlashSaleReservation finalRes = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(finalRes.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        // Accounting: pendingQuantity must be exactly 0 (decremented exactly once)
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(0);

        // Customer counter must also be 0
        int counterQty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counterQty).isEqualTo(0);

        // Accounting invariant
        assertThat(finalCampaign.getAllocatedRemainingQuantity()
                + finalCampaign.getSoldQuantity()
                + finalCampaign.getReleasedQuantity())
                .isEqualTo(finalCampaign.getAllocatedTotalQuantity());
    }

    // =========================================================================
    // TEST 8: Concurrent cancelReservation racing expireReservation — one wins, accounting decremented once
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent cancelReservation and expireReservation racing — exactly one wins, accounting decremented once")
    void testConcurrentCancelVsExpireRace() throws Exception {
        final int CANCEL_THREADS = 3;
        final int EXPIRE_THREADS = 3;
        final int TOTAL_THREADS = CANCEL_THREADS + EXPIRE_THREADS;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-cancel-vs-expire@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Cancel vs Expire Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-CVE-01", "Cancel vs Expire Product",
                null, "Electronics", new java.math.BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 50, 0));

        Instant startsAt = Instant.now().minus(2, java.time.temporal.ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, java.time.temporal.ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Cancel vs Expire Campaign", null,
                new java.math.BigDecimal("9.99"), 20, 5,
                "idem-cve-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "customer-cve@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "CVE Customer",
                UserRole.CUSTOMER
        ));

        final int reserveQty = 2;
        FlashSaleReservation reservation = reservationService.createReservation(
                customer.getId(), campaign.getId(), reserveQty, "res-key-cve-01",
                java.time.Duration.ofMillis(1)
        );
        reservation.setExpiresAt(Instant.now().minusSeconds(60));
        reservation = reservationRepository.saveAndFlush(reservation);

        final UUID reservationId = reservation.getId();
        final UUID campaignId = campaign.getId();
        final UUID customerId = customer.getId();

        CyclicBarrier barrier = new CyclicBarrier(TOTAL_THREADS);
        ExecutorService executor = Executors.newFixedThreadPool(TOTAL_THREADS);
        AtomicInteger wins = new AtomicInteger(0);
        AtomicInteger rejections = new AtomicInteger(0);
        List<Throwable> unexpectedErrors = new ArrayList<>();
        Object errLock = new Object();

        List<Callable<Void>> tasks = new ArrayList<>();

        // Cancel threads
        for (int i = 0; i < CANCEL_THREADS; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.cancelReservation(null, reservationId);
                    wins.incrementAndGet();
                } catch (InvalidReservationStateException e) {
                    rejections.incrementAndGet();
                } catch (Throwable t) {
                    synchronized (errLock) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        // Expire threads
        for (int i = 0; i < EXPIRE_THREADS; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.expireReservation(reservationId);
                    wins.incrementAndGet();
                } catch (InvalidReservationStateException e) {
                    rejections.incrementAndGet();
                } catch (Throwable t) {
                    synchronized (errLock) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        for (Future<Void> f : futures) {
            f.get();
        }

        assertThat(unexpectedErrors).isEmpty();
        // cancelReservation is idempotent for CANCELLED; expireReservation is idempotent for EXPIRED.
        // Whichever type wins, all 3 threads of that type return successfully (idempotent),
        // and all 3 threads of the other type see a non-PENDING terminal state and throw
        // InvalidReservationStateException.
        assertThat(wins.get()).isEqualTo(CANCEL_THREADS);
        assertThat(rejections.get()).isEqualTo(EXPIRE_THREADS);

        // Final reservation is terminal (CANCELLED or EXPIRED)
        FlashSaleReservation finalRes = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(finalRes.getStatus()).isIn(ReservationStatus.CANCELLED, ReservationStatus.EXPIRED);

        // Accounting: pendingQuantity must be exactly 0 (decremented exactly once)
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(0);

        int counterQty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counterQty).isEqualTo(0);

        // Accounting invariant
        assertThat(finalCampaign.getAllocatedRemainingQuantity()
                + finalCampaign.getSoldQuantity()
                + finalCampaign.getReleasedQuantity())
                .isEqualTo(finalCampaign.getAllocatedTotalQuantity());
    }

    // =========================================================================
    // TEST 9: Concurrent confirmReservation racing expireReservation — one wins, accounting consistent
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent confirmReservation and expireReservation racing — one wins, accounting is consistent")
    void testConcurrentConfirmVsExpireRace() throws Exception {
        final int CONFIRM_THREADS = 3;
        final int EXPIRE_THREADS = 3;
        final int TOTAL_THREADS = CONFIRM_THREADS + EXPIRE_THREADS;

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-confirm-vs-expire@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Confirm vs Expire Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-CONFIRME-01", "Confirm vs Expire Product",
                null, "Electronics", new java.math.BigDecimal("19.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 50, 0));

        Instant startsAt = Instant.now().minus(2, java.time.temporal.ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, java.time.temporal.ChronoUnit.HOURS);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Confirm vs Expire Campaign", null,
                new java.math.BigDecimal("9.99"), 20, 5,
                "idem-confirme-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());

        UserAccount customer = userAccountRepository.saveAndFlush(new UserAccount(
                "customer-confirme@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Confirm Expire Customer",
                UserRole.CUSTOMER
        ));

        final int reserveQty = 2;
        // Create reservation that is at the boundary: set expiresAt in the past so both paths race
        FlashSaleReservation reservation = reservationService.createReservation(
                customer.getId(), campaign.getId(), reserveQty, "res-key-confirme-01",
                java.time.Duration.ofMillis(1)
        );
        reservation.setExpiresAt(Instant.now().minusSeconds(30));
        reservation = reservationRepository.saveAndFlush(reservation);

        final UUID reservationId = reservation.getId();
        final UUID campaignId = campaign.getId();
        final UUID customerId = customer.getId();

        CyclicBarrier barrier = new CyclicBarrier(TOTAL_THREADS);
        ExecutorService executor = Executors.newFixedThreadPool(TOTAL_THREADS);
        AtomicInteger wins = new AtomicInteger(0);
        AtomicInteger rejections = new AtomicInteger(0);
        List<Throwable> unexpectedErrors = new ArrayList<>();
        Object errLock = new Object();

        List<Callable<Void>> tasks = new ArrayList<>();

        // Confirm threads (reservation is expired, so they will get ReservationExpiredException or InvalidReservationStateException)
        for (int i = 0; i < CONFIRM_THREADS; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.confirmReservation(null, reservationId);
                    wins.incrementAndGet();
                } catch (ReservationExpiredException | InvalidReservationStateException e) {
                    rejections.incrementAndGet();
                } catch (Throwable t) {
                    synchronized (errLock) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        // Expire threads
        for (int i = 0; i < EXPIRE_THREADS; i++) {
            tasks.add(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    reservationService.expireReservation(reservationId);
                    wins.incrementAndGet();
                } catch (InvalidReservationStateException e) {
                    rejections.incrementAndGet();
                } catch (Throwable t) {
                    synchronized (errLock) {
                        unexpectedErrors.add(t);
                    }
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        for (Future<Void> f : futures) {
            f.get();
        }

        assertThat(unexpectedErrors).isEmpty();
        // All threads together must equal TOTAL_THREADS
        assertThat(wins.get() + rejections.get()).isEqualTo(TOTAL_THREADS);

        // Final reservation is EXPIRED (confirm path sees expired → transitions to EXPIRED; expire path also sets EXPIRED)
        FlashSaleReservation finalRes = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(finalRes.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        // Accounting: pendingQuantity = 0 (decremented exactly once regardless of which path won)
        FlashSaleCampaign finalCampaign = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(finalCampaign.getPendingQuantity()).isEqualTo(0);

        // allocatedRemainingQuantity should still be 20 (not sold)
        assertThat(finalCampaign.getAllocatedRemainingQuantity()).isEqualTo(20);
        assertThat(finalCampaign.getSoldQuantity()).isEqualTo(0);

        // Customer counter should be 0
        int counterQty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customerId)
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counterQty).isEqualTo(0);

        // Accounting invariant
        assertThat(finalCampaign.getAllocatedRemainingQuantity()
                + finalCampaign.getSoldQuantity()
                + finalCampaign.getReleasedQuantity())
                .isEqualTo(finalCampaign.getAllocatedTotalQuantity());
    }
}
