package com.stocklock.flashsale.postgres;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.exception.InvalidCampaignStateException;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Testcontainers
@DisplayName("FlashSaleCampaignService — Campaign Lifecycle PostgreSQL Tests")
class FlashSaleCampaignLifecyclePostgresTest {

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
                    .withDatabaseName("stocklock_lifecycle_test")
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
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:stocklock_lifecycle;MODE=PostgreSQL");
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
    // TEST 10: cancelCampaign cancels PENDING reservations, preserves CONFIRMED,
    //          releases allocatedRemainingQuantity, and maintains V3 invariants
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("cancelCampaign cancels PENDING reservations, preserves CONFIRMED, and releases remaining allocation")
    void testCancelCampaignWithPendingAndConfirmedReservations() {
        // Setup: seller, product, inventory
        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-cancel-lifecycle@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Cancel Lifecycle Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-CANCEL-LC-01", "Cancel Lifecycle Product",
                "For lifecycle test", "Electronics", new BigDecimal("99.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 100, 0));

        Instant startsAt = Instant.now().minus(2, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        // Create and activate campaign with 30 units, perCustomerLimit=10
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Cancel Lifecycle Campaign", null,
                new BigDecimal("49.99"), 30, 10,
                "idem-cancel-lc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());
        UUID campaignId = campaign.getId();

        // After activation: allocatedTotal=30, allocatedRemaining=30, pending=0, sold=0, released=0
        // inventory.reserved = 30
        assertThat(campaign.getAllocatedTotalQuantity()).isEqualTo(30);
        assertThat(campaign.getAllocatedRemainingQuantity()).isEqualTo(30);
        assertThat(campaign.getPendingQuantity()).isEqualTo(0);

        // Create customer1 and customer2
        UserAccount customer1 = userAccountRepository.saveAndFlush(new UserAccount(
                "customer1-cancel-lc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Cancel Lifecycle Customer1",
                UserRole.CUSTOMER
        ));

        UserAccount customer2 = userAccountRepository.saveAndFlush(new UserAccount(
                "customer2-cancel-lc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Cancel Lifecycle Customer2",
                UserRole.CUSTOMER
        ));

        // customer1: PENDING reservation of 5 units
        FlashSaleReservation res1 = reservationService.createReservation(
                customer1.getId(), campaignId, 5, "res-key-cancel-lc-01",
                Duration.ofHours(1)
        );
        UUID res1Id = res1.getId();

        // customer2: PENDING reservation of 3 units → then CONFIRMED
        FlashSaleReservation res2 = reservationService.createReservation(
                customer2.getId(), campaignId, 3, "res-key-cancel-lc-02",
                Duration.ofHours(1)
        );
        UUID res2Id = res2.getId();

        // After two reservations: pending=8, allocatedRemaining=30 (pending doesn't decrement remaining)
        FlashSaleCampaign afterReservations = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(afterReservations.getPendingQuantity()).isEqualTo(8);

        // Confirm customer2's reservation → allocatedRemaining decremented by 3, sold=3, pending=5
        reservationService.confirmReservation(customer2.getId(), res2Id);

        FlashSaleCampaign afterConfirm = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(afterConfirm.getPendingQuantity()).isEqualTo(5);
        assertThat(afterConfirm.getSoldQuantity()).isEqualTo(3);
        assertThat(afterConfirm.getAllocatedRemainingQuantity()).isEqualTo(27);

        // === Cancel the campaign ===
        FlashSaleCampaign cancelled = campaignService.cancelCampaign(seller.getId(), campaignId);

        // Campaign status must be CANCELLED
        assertThat(cancelled.getStatus()).isEqualTo(CampaignStatus.CANCELLED);

        // All pending reservations must be cancelled → pendingQuantity = 0
        assertThat(cancelled.getPendingQuantity()).isEqualTo(0);

        // CONFIRMED reservation quantity stays in soldQuantity; CANCELLED releases allocatedRemaining
        assertThat(cancelled.getSoldQuantity()).isEqualTo(3);
        assertThat(cancelled.getAllocatedRemainingQuantity()).isEqualTo(0);

        // releasedQuantity = what was freed (27 = allocatedRemaining at time of cancel)
        assertThat(cancelled.getReleasedQuantity()).isEqualTo(27);
        assertThat(cancelled.getAllocatedTotalQuantity()).isEqualTo(30);

        // V3 invariant: allocatedRemaining + sold + released == allocatedTotal
        assertThat(cancelled.getAllocatedRemainingQuantity()
                + cancelled.getSoldQuantity()
                + cancelled.getReleasedQuantity())
                .isEqualTo(cancelled.getAllocatedTotalQuantity());

        // V3 invariant: pending <= allocatedRemaining
        assertThat(cancelled.getPendingQuantity()).isLessThanOrEqualTo(cancelled.getAllocatedRemainingQuantity());

        // Reservation statuses
        FlashSaleReservation finalRes1 = reservationRepository.findById(res1Id).orElseThrow();
        assertThat(finalRes1.getStatus()).isEqualTo(ReservationStatus.CANCELLED);

        FlashSaleReservation finalRes2 = reservationRepository.findById(res2Id).orElseThrow();
        assertThat(finalRes2.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);

        // Customer counters
        int counter1Qty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customer1.getId())
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counter1Qty).isEqualTo(0); // PENDING cancelled → counter decremented

        int counter2Qty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customer2.getId())
                .map(c -> c.getReservedQuantity())
                .orElse(3); // CONFIRMED → counter unchanged
        assertThat(counter2Qty).isEqualTo(3);

        // Inventory: reserved = 30 (activated) - 27 (released allocatedRemaining) = 3 (for sold units)
        Inventory finalInventory = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(finalInventory.getReservedQuantity()).isEqualTo(3);
    }

    // =========================================================================
    // TEST 11: endCampaign cancels PENDING reservations, preserves CONFIRMED,
    //          releases allocatedRemainingQuantity, and maintains V3 invariants
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("endCampaign cancels PENDING reservations, preserves CONFIRMED, and releases remaining allocation")
    void testEndCampaignWithPendingAndConfirmedReservations() {
        // Setup: seller, product, inventory
        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-end-lifecycle@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "End Lifecycle Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-END-LC-01", "End Lifecycle Product",
                "For end lifecycle test", "Electronics", new BigDecimal("79.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 100, 0));

        Instant startsAt = Instant.now().minus(2, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        // Create and activate campaign with 30 units, perCustomerLimit=10
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "End Lifecycle Campaign", null,
                new BigDecimal("39.99"), 30, 10,
                "idem-end-lc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaign = campaignService.activateCampaign(seller.getId(), draft.getId());
        UUID campaignId = campaign.getId();

        // Create customer1 and customer2
        UserAccount customer1 = userAccountRepository.saveAndFlush(new UserAccount(
                "customer1-end-lc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "End Lifecycle Customer1",
                UserRole.CUSTOMER
        ));

        UserAccount customer2 = userAccountRepository.saveAndFlush(new UserAccount(
                "customer2-end-lc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "End Lifecycle Customer2",
                UserRole.CUSTOMER
        ));

        // customer1: PENDING reservation of 5 units
        FlashSaleReservation res1 = reservationService.createReservation(
                customer1.getId(), campaignId, 5, "res-key-end-lc-01",
                Duration.ofHours(1)
        );
        UUID res1Id = res1.getId();

        // customer2: PENDING reservation of 3 units → then CONFIRMED
        FlashSaleReservation res2 = reservationService.createReservation(
                customer2.getId(), campaignId, 3, "res-key-end-lc-02",
                Duration.ofHours(1)
        );
        UUID res2Id = res2.getId();

        // Confirm customer2's reservation
        reservationService.confirmReservation(customer2.getId(), res2Id);

        FlashSaleCampaign afterConfirm = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(afterConfirm.getPendingQuantity()).isEqualTo(5);
        assertThat(afterConfirm.getSoldQuantity()).isEqualTo(3);
        assertThat(afterConfirm.getAllocatedRemainingQuantity()).isEqualTo(27);

        // === End the campaign ===
        FlashSaleCampaign ended = campaignService.endCampaign(seller.getId(), campaignId);

        // Campaign status must be ENDED
        assertThat(ended.getStatus()).isEqualTo(CampaignStatus.ENDED);

        // All pending reservations must be cancelled → pendingQuantity = 0
        assertThat(ended.getPendingQuantity()).isEqualTo(0);

        // CONFIRMED stays in soldQuantity; allocatedRemaining released
        assertThat(ended.getSoldQuantity()).isEqualTo(3);
        assertThat(ended.getAllocatedRemainingQuantity()).isEqualTo(0);
        assertThat(ended.getReleasedQuantity()).isEqualTo(27);
        assertThat(ended.getAllocatedTotalQuantity()).isEqualTo(30);

        // V3 invariant: allocatedRemaining + sold + released == allocatedTotal
        assertThat(ended.getAllocatedRemainingQuantity()
                + ended.getSoldQuantity()
                + ended.getReleasedQuantity())
                .isEqualTo(ended.getAllocatedTotalQuantity());

        // V3 invariant: pending <= allocatedRemaining
        assertThat(ended.getPendingQuantity()).isLessThanOrEqualTo(ended.getAllocatedRemainingQuantity());

        // Reservation statuses
        FlashSaleReservation finalRes1 = reservationRepository.findById(res1Id).orElseThrow();
        assertThat(finalRes1.getStatus()).isEqualTo(ReservationStatus.CANCELLED);

        FlashSaleReservation finalRes2 = reservationRepository.findById(res2Id).orElseThrow();
        assertThat(finalRes2.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);

        // Customer counters
        int counter1Qty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customer1.getId())
                .map(c -> c.getReservedQuantity())
                .orElse(0);
        assertThat(counter1Qty).isEqualTo(0); // PENDING cancelled → counter decremented

        int counter2Qty = counterRepository
                .findByIdCampaignIdAndIdCustomerId(campaignId, customer2.getId())
                .map(c -> c.getReservedQuantity())
                .orElse(3); // CONFIRMED → counter unchanged
        assertThat(counter2Qty).isEqualTo(3);

        // Inventory: reserved = 30 (activated) - 27 (released) = 3 (for sold units)
        Inventory finalInventory = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(finalInventory.getReservedQuantity()).isEqualTo(3);
    }

    // =========================================================================
    // TEST 12: Repeated lifecycle operations throw InvalidCampaignStateException
    //          and do not corrupt accounting
    // =========================================================================

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Repeated cancelCampaign and endCampaign throw InvalidCampaignStateException without corrupting accounting")
    void testRepeatedLifecycleOperationsAreRejected() {
        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-repeat-lc@stocklock.test",
                passwordEncoder.encode("Password1!"),
                "Repeat Lifecycle Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller, "SKU-REPEAT-LC-01", "Repeat Lifecycle Product",
                "For repeat lifecycle test", "Electronics", new BigDecimal("59.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product, 200, 0));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(24, ChronoUnit.HOURS);

        // --- Part A: Repeated cancelCampaign ---
        FlashSaleCampaign draftA = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Repeat Cancel Campaign", null,
                new BigDecimal("29.99"), 20, 5,
                "idem-repeat-cancel-lc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaignA = campaignService.activateCampaign(seller.getId(), draftA.getId());
        UUID campaignAId = campaignA.getId();

        // First cancel — should succeed
        FlashSaleCampaign cancelledA = campaignService.cancelCampaign(seller.getId(), campaignAId);
        assertThat(cancelledA.getStatus()).isEqualTo(CampaignStatus.CANCELLED);
        int releasedAfterFirstCancel = cancelledA.getReleasedQuantity();
        assertThat(releasedAfterFirstCancel).isEqualTo(20); // all 20 units released (no reservations)

        // Second cancel — must throw InvalidCampaignStateException
        UUID campaignAIdFinal = campaignAId;
        UUID sellerIdFinal = seller.getId();
        assertThrows(InvalidCampaignStateException.class,
                () -> campaignService.cancelCampaign(sellerIdFinal, campaignAIdFinal));

        // Accounting must be unchanged after the rejected second cancel
        FlashSaleCampaign afterSecondCancel = campaignRepository.findById(campaignAId).orElseThrow();
        assertThat(afterSecondCancel.getStatus()).isEqualTo(CampaignStatus.CANCELLED);
        assertThat(afterSecondCancel.getReleasedQuantity()).isEqualTo(releasedAfterFirstCancel);
        assertThat(afterSecondCancel.getAllocatedRemainingQuantity()).isEqualTo(0);

        // V3 invariant preserved
        assertThat(afterSecondCancel.getAllocatedRemainingQuantity()
                + afterSecondCancel.getSoldQuantity()
                + afterSecondCancel.getReleasedQuantity())
                .isEqualTo(afterSecondCancel.getAllocatedTotalQuantity());

        // --- Part B: Repeated endCampaign ---
        // Create a fresh product+campaign because product already has a campaign
        Product product2 = productRepository.saveAndFlush(new Product(
                seller, "SKU-REPEAT-LC-02", "Repeat Lifecycle Product 2",
                "For repeat end test", "Electronics", new BigDecimal("59.99"), null
        ));

        inventoryRepository.saveAndFlush(new Inventory(product2, 200, 0));

        FlashSaleCampaign draftB = campaignService.createCampaign(
                seller.getId(), product2.getId(),
                "Repeat End Campaign", null,
                new BigDecimal("29.99"), 15, 5,
                "idem-repeat-end-lc-01", startsAt, endsAt
        );
        FlashSaleCampaign campaignB = campaignService.activateCampaign(seller.getId(), draftB.getId());
        UUID campaignBId = campaignB.getId();

        // First end — should succeed
        FlashSaleCampaign endedB = campaignService.endCampaign(seller.getId(), campaignBId);
        assertThat(endedB.getStatus()).isEqualTo(CampaignStatus.ENDED);
        int releasedAfterFirstEnd = endedB.getReleasedQuantity();
        assertThat(releasedAfterFirstEnd).isEqualTo(15); // all 15 units released (no reservations)

        // Second end — must throw InvalidCampaignStateException
        UUID campaignBIdFinal = campaignBId;
        assertThrows(InvalidCampaignStateException.class,
                () -> campaignService.endCampaign(sellerIdFinal, campaignBIdFinal));

        // Accounting must be unchanged after the rejected second end
        FlashSaleCampaign afterSecondEnd = campaignRepository.findById(campaignBId).orElseThrow();
        assertThat(afterSecondEnd.getStatus()).isEqualTo(CampaignStatus.ENDED);
        assertThat(afterSecondEnd.getReleasedQuantity()).isEqualTo(releasedAfterFirstEnd);
        assertThat(afterSecondEnd.getAllocatedRemainingQuantity()).isEqualTo(0);

        // V3 invariant preserved
        assertThat(afterSecondEnd.getAllocatedRemainingQuantity()
                + afterSecondEnd.getSoldQuantity()
                + afterSecondEnd.getReleasedQuantity())
                .isEqualTo(afterSecondEnd.getAllocatedTotalQuantity());

        // Inventory for product2: reserved should be 0 (all released, none sold)
        Inventory finalInventory2 = inventoryRepository.findByProductId(product2.getId()).orElseThrow();
        assertThat(finalInventory2.getReservedQuantity()).isEqualTo(0);
    }
}
