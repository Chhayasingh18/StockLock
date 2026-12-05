package com.stocklock.flashsale.postgres;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.exception.InsufficientInventoryException;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.product.entity.Product;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
@DisplayName("Real Service-Level Concurrency PostgreSQL Integration Test")
class FlashSaleServiceConcurrencyPostgresTest {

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
                    .withDatabaseName("stocklock_test")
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
            // Fallback for environments where Docker is absent
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:stocklock_svc_conc;MODE=PostgreSQL");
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

    @Autowired
    private FlashSaleCampaignService campaignService;

    @Autowired
    private FlashSaleCampaignRepository campaignRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @AfterEach
    void cleanUp() {
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent FlashSaleCampaignService.activateCampaign invocations competing for inventory prevent overselling")
    void testConcurrentServiceActivationPreventsOverselling() throws Exception {
        // Step 1: Clean and seed test data committed to PostgreSQL (outside test transaction)
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        UserAccount seller = userAccountRepository.saveAndFlush(new UserAccount(
                "seller-service-concurrency@stocklock.test",
                passwordEncoder.encode("Password123!"),
                "Concurrency Test Seller",
                UserRole.SELLER
        ));

        Product product = productRepository.saveAndFlush(new Product(
                seller,
                "SKU-SVC-CONC-01",
                "Concurrent Flash Product",
                "Product for real service concurrency test",
                "Electronics",
                new BigDecimal("59.99"),
                null
        ));

        // Available inventory = 100 on-hand, 0 reserved
        Inventory inventory = inventoryRepository.saveAndFlush(new Inventory(product, 100, 0));

        Instant now = Instant.now();
        Instant startsAt = now.plus(1, ChronoUnit.HOURS);
        Instant endsAt = now.plus(5, ChronoUnit.HOURS);

        // Create two SCHEDULED campaigns, each requesting the entire available pool of 100 units
        FlashSaleCampaign campaignA = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Flash Sale Campaign A", "Competing Campaign A",
                new BigDecimal("29.99"), 100, 2,
                "idem-svc-conc-a", startsAt, endsAt
        );
        campaignService.scheduleCampaign(seller.getId(), campaignA.getId());

        FlashSaleCampaign campaignB = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Flash Sale Campaign B", "Competing Campaign B",
                new BigDecimal("29.99"), 100, 2,
                "idem-svc-conc-b", startsAt, endsAt
        );
        campaignService.scheduleCampaign(seller.getId(), campaignB.getId());

        // Step 2: Set up 2 worker threads with CyclicBarrier to trigger simultaneous service invocations
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        Callable<FlashSaleCampaign> taskA = () -> {
            barrier.await(10, TimeUnit.SECONDS);
            return campaignService.activateCampaign(seller.getId(), campaignA.getId());
        };

        Callable<FlashSaleCampaign> taskB = () -> {
            barrier.await(10, TimeUnit.SECONDS);
            return campaignService.activateCampaign(seller.getId(), campaignB.getId());
        };

        Future<FlashSaleCampaign> futureA = executor.submit(taskA);
        Future<FlashSaleCampaign> futureB = executor.submit(taskB);

        // Step 3: Await thread execution results
        FlashSaleCampaign successCampaign = null;
        Throwable failureException = null;

        try {
            successCampaign = futureA.get(15, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            failureException = e.getCause();
        }

        try {
            FlashSaleCampaign bResult = futureB.get(15, TimeUnit.SECONDS);
            if (successCampaign == null) {
                successCampaign = bResult;
            }
        } catch (ExecutionException e) {
            if (failureException == null) {
                failureException = e.getCause();
            }
        }

        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS), "Executor must terminate within timeout");

        // Step 4: Verify that exactly one service invocation succeeded and one threw InsufficientInventoryException
        assertThat(successCampaign).as("Exactly one campaign activation must succeed").isNotNull();
        assertThat(failureException).as("The competing activation must throw an exception").isNotNull();
        assertThat(failureException)
                .as("Failure must be InsufficientInventoryException")
                .isInstanceOf(InsufficientInventoryException.class);

        // Step 5: Verify final database state in PostgreSQL
        Inventory finalInventory = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(finalInventory.getOnHandQuantity())
                .as("On-hand quantity must remain 100")
                .isEqualTo(100);
        assertThat(finalInventory.getReservedQuantity())
                .as("Reserved quantity must be exactly 100, NEVER 200 (no overselling)")
                .isEqualTo(100);

        FlashSaleCampaign freshA = campaignRepository.findById(campaignA.getId()).orElseThrow();
        FlashSaleCampaign freshB = campaignRepository.findById(campaignB.getId()).orElseThrow();

        // Exactly one campaign must be ACTIVE, and the loser must remain SCHEDULED with 0 allocated stock
        if (freshA.getStatus() == CampaignStatus.ACTIVE) {
            // Campaign A succeeded
            assertThat(freshA.getAllocatedTotalQuantity()).isEqualTo(100);
            assertThat(freshA.getAllocatedRemainingQuantity()).isEqualTo(100);
            assertThat(freshA.getPendingQuantity()).isEqualTo(0);
            assertThat(freshA.getSoldQuantity()).isEqualTo(0);
            assertThat(freshA.getReleasedQuantity()).isEqualTo(0);

            // Campaign B failed and rolled back cleanly with no partial changes
            assertThat(freshB.getStatus()).isEqualTo(CampaignStatus.SCHEDULED);
            assertThat(freshB.getAllocatedTotalQuantity()).isEqualTo(0);
            assertThat(freshB.getAllocatedRemainingQuantity()).isEqualTo(0);
            assertThat(freshB.getPendingQuantity()).isEqualTo(0);
            assertThat(freshB.getSoldQuantity()).isEqualTo(0);
            assertThat(freshB.getReleasedQuantity()).isEqualTo(0);
        } else {
            // Campaign B succeeded
            assertThat(freshB.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
            assertThat(freshB.getAllocatedTotalQuantity()).isEqualTo(100);
            assertThat(freshB.getAllocatedRemainingQuantity()).isEqualTo(100);
            assertThat(freshB.getPendingQuantity()).isEqualTo(0);
            assertThat(freshB.getSoldQuantity()).isEqualTo(0);
            assertThat(freshB.getReleasedQuantity()).isEqualTo(0);

            // Campaign A failed and rolled back cleanly with no partial changes
            assertThat(freshA.getStatus()).isEqualTo(CampaignStatus.SCHEDULED);
            assertThat(freshA.getAllocatedTotalQuantity()).isEqualTo(0);
            assertThat(freshA.getAllocatedRemainingQuantity()).isEqualTo(0);
            assertThat(freshA.getPendingQuantity()).isEqualTo(0);
            assertThat(freshA.getSoldQuantity()).isEqualTo(0);
            assertThat(freshA.getReleasedQuantity()).isEqualTo(0);
        }
    }
}
