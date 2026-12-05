package com.stocklock.flashsale.postgres;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@DisplayName("Flash Sale Activation Concurrency PostgreSQL Test")
class FlashSaleConcurrencyPostgresTest {

    private static PostgreSQLContainer<?> postgresContainer;
    private static String jdbcUrl;
    private static String username;
    private static String password;

    static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    @BeforeAll
    static void setUp() {
        if (!isDockerAvailable()) {
            return;
        }
        postgresContainer = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("stocklock_test")
                .withUsername("stocklock")
                .withPassword("stocklock");
        postgresContainer.start();

        jdbcUrl = postgresContainer.getJdbcUrl();
        username = postgresContainer.getUsername();
        password = postgresContainer.getPassword();

        // Execute migrations
        Flyway flyway = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .load();
        flyway.migrate();
    }

    @AfterAll
    static void tearDown() {
        if (postgresContainer != null && postgresContainer.isRunning()) {
            postgresContainer.stop();
        }
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("Concurrent campaign activation competing for inventory prevents overselling")
    void testConcurrentCampaignActivationPreventsOverselling() throws Exception {
        UUID sellerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID campaignAId = UUID.randomUUID();
        UUID campaignBId = UUID.randomUUID();
        Instant now = Instant.now();
        Instant startsAt = now.plus(1, ChronoUnit.HOURS);
        Instant endsAt = now.plus(5, ChronoUnit.HOURS);

        // 1. Setup base data: Seller, Product, Inventory (100 on-hand, 0 reserved)
        try (Connection conn = getConnection()) {
            insertUser(conn, sellerId, "seller-concurrency@stocklock.test", "SELLER", now);
            insertProduct(conn, productId, sellerId, "SKU-CONC-01", now);
            insertInventory(conn, productId, 100, 0, now);

            // 2. Insert two SCHEDULED campaigns, each requesting 100 units
            insertCampaign(conn, campaignAId, sellerId, productId, "Campaign A",
                    new BigDecimal("29.99"), 100, "SCHEDULED", "idem-conc-a", startsAt, endsAt, now);
            insertCampaign(conn, campaignBId, sellerId, productId, "Campaign B",
                    new BigDecimal("29.99"), 100, "SCHEDULED", "idem-conc-b", startsAt, endsAt, now);
        }

        // 3. Concurrently activate both campaigns using 2 threads and CyclicBarrier
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        Callable<Boolean> activateTaskA = () -> executeActivation(campaignAId, productId, barrier);
        Callable<Boolean> activateTaskB = () -> executeActivation(campaignBId, productId, barrier);

        Future<Boolean> futureA = executor.submit(activateTaskA);
        Future<Boolean> futureB = executor.submit(activateTaskB);

        boolean resultA = futureA.get(15, TimeUnit.SECONDS);
        boolean resultB = futureB.get(15, TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly one should succeed and one should fail due to insufficient inventory
        assertTrue(resultA ^ resultB, "Exactly one campaign activation must succeed (XOR)");

        // 4. Verify database state
        try (Connection conn = getConnection()) {
            // Inventory must have reserved exactly 100 units, NOT 200 (no overselling)
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT on_hand_quantity, reserved_quantity FROM inventory WHERE product_id = ?")) {
                stmt.setObject(1, productId);
                try (ResultSet rs = stmt.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(100, rs.getInt("on_hand_quantity"));
                    assertEquals(100, rs.getInt("reserved_quantity"),
                            "Reserved quantity must equal 100, preventing any oversell");
                }
            }

            // Check campaign statuses
            int activeCampaignCount = 0;
            int scheduledCampaignCount = 0;
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT id, status, allocated_total_quantity, allocated_remaining_quantity " +
                    "FROM flash_sale_campaigns WHERE id IN (?, ?)")) {
                stmt.setObject(1, campaignAId);
                stmt.setObject(2, campaignBId);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        String status = rs.getString("status");
                        int allocatedTotal = rs.getInt("allocated_total_quantity");
                        int allocatedRemaining = rs.getInt("allocated_remaining_quantity");
                        if ("ACTIVE".equals(status)) {
                            activeCampaignCount++;
                            assertEquals(100, allocatedTotal);
                            assertEquals(100, allocatedRemaining);
                        } else if ("SCHEDULED".equals(status)) {
                            scheduledCampaignCount++;
                            assertEquals(0, allocatedTotal);
                            assertEquals(0, allocatedRemaining);
                        }
                    }
                }
            }
            assertEquals(1, activeCampaignCount, "Exactly one campaign must be in ACTIVE status");
            assertEquals(1, scheduledCampaignCount, "The other campaign must remain in SCHEDULED status");
        }
    }

    /**
     * Simulates the FlashSaleCampaignService activation transaction:
     * 1. Lock campaign row (PESSIMISTIC_WRITE)
     * 2. Lock inventory row (PESSIMISTIC_WRITE)
     * 3. Check (on_hand - reserved) >= requested
     * 4. Update inventory and campaign, then COMMIT; else ROLLBACK.
     */
    private boolean executeActivation(UUID campaignId, UUID productId, CyclicBarrier barrier) {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            conn.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);

            // Wait for both threads to hit the starting gate
            barrier.await();

            int requestedQuantity;
            // Step 1: PESSIMISTIC lock on campaign
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT requested_quantity, status FROM flash_sale_campaigns WHERE id = ? FOR UPDATE")) {
                stmt.setObject(1, campaignId);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) {
                        conn.rollback();
                        return false;
                    }
                    requestedQuantity = rs.getInt("requested_quantity");
                }
            }

            // Step 2: PESSIMISTIC lock on inventory (ordering: campaign -> inventory)
            int onHand;
            int reserved;
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT on_hand_quantity, reserved_quantity FROM inventory WHERE product_id = ? FOR UPDATE")) {
                stmt.setObject(1, productId);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) {
                        conn.rollback();
                        return false;
                    }
                    onHand = rs.getInt("on_hand_quantity");
                    reserved = rs.getInt("reserved_quantity");
                }
            }

            // Step 3: Check availability
            int available = onHand - reserved;
            if (available < requestedQuantity) {
                // Insufficient inventory — rollback and fail
                conn.rollback();
                return false;
            }

            // Step 4: Update inventory reserved quantity
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE inventory SET reserved_quantity = reserved_quantity + ?, inventory_version = inventory_version + 1, updated_at = ? WHERE product_id = ?")) {
                stmt.setInt(1, requestedQuantity);
                stmt.setTimestamp(2, Timestamp.from(Instant.now()));
                stmt.setObject(3, productId);
                stmt.executeUpdate();
            }

            // Step 5: Update campaign to ACTIVE
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE flash_sale_campaigns SET status = 'ACTIVE', allocated_total_quantity = ?, " +
                    "allocated_remaining_quantity = ?, updated_at = ? WHERE id = ?")) {
                stmt.setInt(1, requestedQuantity);
                stmt.setInt(2, requestedQuantity);
                stmt.setTimestamp(3, Timestamp.from(Instant.now()));
                stmt.setObject(4, campaignId);
                stmt.executeUpdate();
            }

            conn.commit();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void insertUser(Connection conn, UUID id, String email, String role, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO app_users (id, email, password_hash, full_name, role, enabled, created_at, updated_at) " +
                "VALUES (?, ?, 'hash', 'Test User', ?, true, ?, ?)")) {
            stmt.setObject(1, id);
            stmt.setString(2, email);
            stmt.setString(3, role);
            stmt.setTimestamp(4, Timestamp.from(now));
            stmt.setTimestamp(5, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }

    private void insertProduct(Connection conn, UUID id, UUID sellerId, String sku, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO products (id, seller_id, sku, name, description, category, price, active, created_at, updated_at) " +
                "VALUES (?, ?, ?, 'Test Product', 'Desc', 'Electronics', 50.00, true, ?, ?)")) {
            stmt.setObject(1, id);
            stmt.setObject(2, sellerId);
            stmt.setString(3, sku);
            stmt.setTimestamp(4, Timestamp.from(now));
            stmt.setTimestamp(5, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }

    private void insertInventory(Connection conn, UUID productId, int onHand, int reserved, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO inventory (product_id, on_hand_quantity, reserved_quantity, inventory_version, updated_at) " +
                "VALUES (?, ?, ?, 0, ?)")) {
            stmt.setObject(1, productId);
            stmt.setInt(2, onHand);
            stmt.setInt(3, reserved);
            stmt.setTimestamp(4, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }

    private void insertCampaign(Connection conn, UUID id, UUID sellerId, UUID productId, String name,
                                BigDecimal price, int requestedQty, String status, String idempotencyKey,
                                Instant startsAt, Instant endsAt, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO flash_sale_campaigns (id, seller_id, product_id, name, campaign_price, " +
                "requested_quantity, allocated_total_quantity, allocated_remaining_quantity, pending_quantity, " +
                "sold_quantity, released_quantity, per_customer_limit, status, idempotency_key, " +
                "starts_at, ends_at, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, 0, 0, 0, 0, 0, 2, ?, ?, ?, ?, ?, ?)")) {
            stmt.setObject(1, id);
            stmt.setObject(2, sellerId);
            stmt.setObject(3, productId);
            stmt.setString(4, name);
            stmt.setBigDecimal(5, price);
            stmt.setInt(6, requestedQty);
            stmt.setString(7, status);
            stmt.setString(8, idempotencyKey);
            stmt.setTimestamp(9, Timestamp.from(startsAt));
            stmt.setTimestamp(10, Timestamp.from(endsAt));
            stmt.setTimestamp(11, Timestamp.from(now));
            stmt.setTimestamp(12, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }
}
