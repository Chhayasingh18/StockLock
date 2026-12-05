package com.stocklock.migration;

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
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@DisplayName("Flyway V3 Migration PostgreSQL Integration Test")
class FlywayV3MigrationPostgresTest {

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
    @DisplayName("Apply V1, V2, and V3 migrations and verify schema objects and constraints")
    void testFlywayV3Migration() throws SQLException {
        // 1. Configure and run Flyway migrations
        Flyway flyway = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .target("3")
                .load();

        var migrationResult = flyway.migrate();
        assertTrue(migrationResult.success, "Flyway migration must succeed");
        assertEquals(3, migrationResult.migrationsExecuted, "Must execute V1, V2, and V3 migrations");

        try (Connection conn = getConnection()) {
            // 2. Verify all three new tables exist in information_schema
            Set<String> tables = new HashSet<>();
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'")) {
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        tables.add(rs.getString("table_name"));
                    }
                }
            }

            assertTrue(tables.contains("flash_sale_campaigns"), "Table flash_sale_campaigns must exist");
            assertTrue(tables.contains("flash_sale_customer_counters"), "Table flash_sale_customer_counters must exist");
            assertTrue(tables.contains("flash_sale_reservations"), "Table flash_sale_reservations must exist");

            // 3. Verify required indexes exist
            Set<String> indexes = new HashSet<>();
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'")) {
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        indexes.add(rs.getString("indexname"));
                    }
                }
            }

            assertTrue(indexes.contains("idx_flash_sale_campaigns_seller_id"));
            assertTrue(indexes.contains("idx_flash_sale_campaigns_product_status"));
            assertTrue(indexes.contains("idx_flash_sale_campaigns_status_dates"));
            assertTrue(indexes.contains("idx_flash_sale_reservations_campaign_status"));
            assertTrue(indexes.contains("idx_flash_sale_reservations_customer_status"));
            assertTrue(indexes.contains("idx_flash_sale_reservations_pending_expires"));
            assertTrue(indexes.contains("idx_flash_sale_customer_counters_customer"));
            assertTrue(indexes.contains("uk_flash_sale_campaigns_seller_idempotency"));
            assertTrue(indexes.contains("uk_flash_sale_reservations_customer_idempotency"));

            // 4. Set up parent entities (app_user as seller, app_user as customer, product)
            UUID sellerId = UUID.randomUUID();
            UUID customerId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Instant now = Instant.now();

            insertUser(conn, sellerId, "seller@stocklock.test", "SELLER", now);
            insertUser(conn, customerId, "customer@stocklock.test", "CUSTOMER", now);
            insertProduct(conn, productId, sellerId, "SKU-FS-01", now);

            // 5. Insert valid campaign in DRAFT state (all allocations 0)
            UUID campaignId = UUID.randomUUID();
            Instant startsAt = now.plus(1, ChronoUnit.HOURS);
            Instant endsAt = now.plus(2, ChronoUnit.HOURS);

            insertCampaign(conn, campaignId, sellerId, productId, "Flash Sale 1",
                    new BigDecimal("49.99"), 100, 0, 0, 0, 0, 0, 2, "DRAFT", "idem-camp-1", startsAt, endsAt, now);

            // 6. Verify seller idempotency uniqueness
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Duplicate Campaign",
                        new BigDecimal("49.99"), 50, 0, 0, 0, 0, 0, 1, "DRAFT", "idem-camp-1", startsAt, endsAt, now);
            }, "Duplicate (seller_id, idempotency_key) must be rejected");

            // 7. Verify invalid quantity combinations are rejected by CHECK constraints
            // Negative requested quantity
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Invalid Requested Qty",
                        new BigDecimal("10.00"), -5, 0, 0, 0, 0, 0, 1, "DRAFT", "idem-fail-1", startsAt, endsAt, now);
            }, "Negative requested_quantity must be rejected");

            // allocated_total not 0 and not equal to requested_quantity
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Partial Allocation",
                        new BigDecimal("10.00"), 100, 50, 50, 0, 0, 0, 1, "ACTIVE", "idem-fail-2", startsAt, endsAt, now);
            }, "allocated_total_quantity not matching requested_quantity must be rejected");

            // Accounting invariant violated: 80 remaining + 10 sold + 0 released != 100 allocated
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Invariant Violation",
                        new BigDecimal("10.00"), 100, 100, 80, 0, 10, 0, 1, "ACTIVE", "idem-fail-3", startsAt, endsAt, now);
            }, "Accounting invariant violation must be rejected");

            // pending_quantity > allocated_remaining_quantity
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Pending Exceeds Remaining",
                        new BigDecimal("10.00"), 100, 100, 10, 20, 0, 0, 1, "ACTIVE", "idem-fail-4", startsAt, endsAt, now);
            }, "pending_quantity > allocated_remaining_quantity must be rejected");

            // 8. Update campaign to ACTIVE (allocated_total = 100, allocated_remaining = 100)
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE flash_sale_campaigns SET status = 'ACTIVE', allocated_total_quantity = 100, " +
                            "allocated_remaining_quantity = 100, updated_at = ? WHERE id = ?")) {
                stmt.setTimestamp(1, Timestamp.from(now));
                stmt.setObject(2, campaignId);
                int updated = stmt.executeUpdate();
                assertEquals(1, updated);
            }

            // 9. Insert customer counter and verify non-negative constraint
            insertCustomerCounter(conn, campaignId, customerId, 2, now);

            assertThrows(SQLException.class, () -> {
                try (PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE flash_sale_customer_counters SET reserved_quantity = -1 WHERE campaign_id = ? AND customer_id = ?")) {
                    stmt.setObject(1, campaignId);
                    stmt.setObject(2, customerId);
                    stmt.executeUpdate();
                }
            }, "Negative reserved_quantity on customer counter must be rejected");

            // 10. Insert valid reservation
            UUID reservationId = UUID.randomUUID();
            Instant expiresAt = now.plus(15, ChronoUnit.MINUTES);
            insertReservation(conn, reservationId, campaignId, customerId, 2, "PENDING", "idem-res-1", expiresAt, now);

            // 11. Verify customer reservation idempotency uniqueness
            assertThrows(SQLException.class, () -> {
                insertReservation(conn, UUID.randomUUID(), campaignId, customerId, 1, "PENDING", "idem-res-1", expiresAt, now);
            }, "Duplicate (customer_id, idempotency_key) must be rejected");

            // 12. Verify reservation quantity >= 1 constraint
            assertThrows(SQLException.class, () -> {
                insertReservation(conn, UUID.randomUUID(), campaignId, customerId, 0, "PENDING", "idem-res-zero", expiresAt, now);
            }, "Reservation quantity < 1 must be rejected");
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
                        "VALUES (?, ?, ?, 'Test Product', 'Desc', 'ELECTRONICS', 99.99, true, ?, ?)")) {
            stmt.setObject(1, id);
            stmt.setObject(2, sellerId);
            stmt.setString(3, sku);
            stmt.setTimestamp(4, Timestamp.from(now));
            stmt.setTimestamp(5, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }

    private void insertCampaign(Connection conn, UUID id, UUID sellerId, UUID productId, String name,
                                BigDecimal price, int requestedQty, int allocatedTotal, int allocatedRem,
                                int pendingQty, int soldQty, int releasedQty, int perCustomerLimit,
                                String status, String idempotencyKey, Instant startsAt, Instant endsAt, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO flash_sale_campaigns (" +
                        "id, seller_id, product_id, name, description, campaign_price, requested_quantity, " +
                        "allocated_total_quantity, allocated_remaining_quantity, pending_quantity, sold_quantity, " +
                        "released_quantity, per_customer_limit, status, idempotency_key, starts_at, ends_at, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 'Desc', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            stmt.setObject(1, id);
            stmt.setObject(2, sellerId);
            stmt.setObject(3, productId);
            stmt.setString(4, name);
            stmt.setBigDecimal(5, price);
            stmt.setInt(6, requestedQty);
            stmt.setInt(7, allocatedTotal);
            stmt.setInt(8, allocatedRem);
            stmt.setInt(9, pendingQty);
            stmt.setInt(10, soldQty);
            stmt.setInt(11, releasedQty);
            stmt.setInt(12, perCustomerLimit);
            stmt.setString(13, status);
            stmt.setString(14, idempotencyKey);
            stmt.setTimestamp(15, Timestamp.from(startsAt));
            stmt.setTimestamp(16, Timestamp.from(endsAt));
            stmt.setTimestamp(17, Timestamp.from(now));
            stmt.setTimestamp(18, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }

    private void insertCustomerCounter(Connection conn, UUID campaignId, UUID customerId, int reservedQty, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO flash_sale_customer_counters (campaign_id, customer_id, reserved_quantity, updated_at) " +
                        "VALUES (?, ?, ?, ?)")) {
            stmt.setObject(1, campaignId);
            stmt.setObject(2, customerId);
            stmt.setInt(3, reservedQty);
            stmt.setTimestamp(4, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }

    private void insertReservation(Connection conn, UUID id, UUID campaignId, UUID customerId, int quantity,
                                   String status, String idempotencyKey, Instant expiresAt, Instant now) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO flash_sale_reservations (id, campaign_id, customer_id, quantity, status, idempotency_key, expires_at, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            stmt.setObject(1, id);
            stmt.setObject(2, campaignId);
            stmt.setObject(3, customerId);
            stmt.setInt(4, quantity);
            stmt.setString(5, status);
            stmt.setString(6, idempotencyKey);
            stmt.setTimestamp(7, Timestamp.from(expiresAt));
            stmt.setTimestamp(8, Timestamp.from(now));
            stmt.setTimestamp(9, Timestamp.from(now));
            stmt.executeUpdate();
        }
    }
}
