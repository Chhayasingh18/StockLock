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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@DisplayName("Flash Sale Entity & Constraint PostgreSQL Integration Test")
class FlashSaleEntityPostgresTest {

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

        // Run Flyway migrations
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
    @DisplayName("Verify real PostgreSQL table persistence and constraint enforcement for Flash Sale schema")
    void testFlashSalePostgresPersistenceAndConstraints() throws SQLException {
        try (Connection conn = getConnection()) {
            UUID sellerId = UUID.randomUUID();
            UUID customerId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Instant now = Instant.now();

            // Insert parent user and product
            insertUser(conn, sellerId, "seller-pg@stocklock.test", "SELLER", now);
            insertUser(conn, customerId, "customer-pg@stocklock.test", "CUSTOMER", now);
            insertProduct(conn, productId, sellerId, "SKU-PG-01", now);

            // Insert campaign in DRAFT
            UUID campaignId = UUID.randomUUID();
            Instant startsAt = now.plus(1, ChronoUnit.HOURS);
            Instant endsAt = now.plus(3, ChronoUnit.HOURS);
            insertCampaign(conn, campaignId, sellerId, productId, "PG Flash Sale",
                    new BigDecimal("39.99"), 100, 0, 0, 0, 0, 0, 2, "DRAFT", "idem-pg-camp-1", startsAt, endsAt, now);

            // Verify campaign row
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT name, status, campaign_price FROM flash_sale_campaigns WHERE id = ?")) {
                stmt.setObject(1, campaignId);
                try (ResultSet rs = stmt.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals("PG Flash Sale", rs.getString("name"));
                    assertEquals("DRAFT", rs.getString("status"));
                    assertEquals(new BigDecimal("39.99"), rs.getBigDecimal("campaign_price"));
                }
            }

            // Verify seller idempotency constraint: duplicate (seller_id, idempotency_key) must fail
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Dup Campaign",
                        new BigDecimal("29.99"), 50, 0, 0, 0, 0, 0, 1, "DRAFT", "idem-pg-camp-1", startsAt, endsAt, now);
            });

            // Transition to ACTIVE (allocated_total = 100, allocated_remaining = 100)
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE flash_sale_campaigns SET status = 'ACTIVE', allocated_total_quantity = 100, " +
                            "allocated_remaining_quantity = 100, updated_at = ? WHERE id = ?")) {
                stmt.setTimestamp(1, Timestamp.from(now));
                stmt.setObject(2, campaignId);
                assertEquals(1, stmt.executeUpdate());
            }

            // Insert customer counter
            insertCustomerCounter(conn, campaignId, customerId, 2, now);

            // Verify customer counter row
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT reserved_quantity FROM flash_sale_customer_counters WHERE campaign_id = ? AND customer_id = ?")) {
                stmt.setObject(1, campaignId);
                stmt.setObject(2, customerId);
                try (ResultSet rs = stmt.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(2, rs.getInt("reserved_quantity"));
                }
            }

            // Insert reservation
            UUID reservationId = UUID.randomUUID();
            Instant expiresAt = now.plus(15, ChronoUnit.MINUTES);
            insertReservation(conn, reservationId, campaignId, customerId, 2, "PENDING", "idem-pg-res-1", expiresAt, now);

            // Verify customer reservation idempotency constraint: duplicate (customer_id, idempotency_key) must fail
            assertThrows(SQLException.class, () -> {
                insertReservation(conn, UUID.randomUUID(), campaignId, customerId, 1, "PENDING", "idem-pg-res-1", expiresAt, now);
            });

            // Verify accounting invariant constraint enforcement:
            // Remaining 80 + Sold 10 + Released 0 != Total 100 -> Must fail
            assertThrows(SQLException.class, () -> {
                insertCampaign(conn, UUID.randomUUID(), sellerId, productId, "Invalid Invariant",
                        new BigDecimal("19.99"), 100, 100, 80, 0, 10, 0, 1, "ACTIVE", "idem-fail-inv", startsAt, endsAt, now);
            });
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
