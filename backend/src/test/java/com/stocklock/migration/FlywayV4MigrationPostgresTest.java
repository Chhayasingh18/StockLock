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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@DisplayName("Flyway V4 Migration PostgreSQL Integration Test")
class FlywayV4MigrationPostgresTest {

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
    @DisplayName("Apply V1-V4 migrations, verify products.image_public_id schema and existing row preservation")
    void testFlywayV4Migration() throws SQLException {
        // 1. Apply V1-V3 first so we can verify V4 against pre-existing product rows
        Flyway v3Flyway = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .target("3")
                .load();
        var v3Result = v3Flyway.migrate();
        assertTrue(v3Result.success, "V1-V3 migrations must succeed");
        assertEquals(3, v3Result.migrationsExecuted, "Must execute V1, V2, and V3 migrations");

        UUID sellerId = UUID.randomUUID();
        UUID existingProductId = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());

        try (Connection conn = getConnection()) {
            try (PreparedStatement userStmt = conn.prepareStatement(
                    "INSERT INTO app_users (id, email, password_hash, full_name, role, enabled, created_at, updated_at) " +
                    "VALUES (?, ?, ?, ?, 'SELLER', true, ?, ?)")) {
                userStmt.setObject(1, sellerId);
                userStmt.setString(2, "v4.seller@stocklock.test");
                userStmt.setString(3, "$2a$12$dummyhashforflywayv4test00000000000000000000000000");
                userStmt.setString(4, "V4 Test Seller");
                userStmt.setTimestamp(5, now);
                userStmt.setTimestamp(6, now);
                userStmt.executeUpdate();
            }

            try (PreparedStatement prodStmt = conn.prepareStatement(
                    "INSERT INTO products (id, seller_id, sku, name, description, category, price, image_url, active, created_at, updated_at) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, true, ?, ?)")) {
                prodStmt.setObject(1, existingProductId);
                prodStmt.setObject(2, sellerId);
                prodStmt.setString(3, "V4-EXISTING-01");
                prodStmt.setString(4, "Existing Pre-V4 Product");
                prodStmt.setString(5, "Created before V4 migration");
                prodStmt.setString(6, "Electronics");
                prodStmt.setBigDecimal(7, new BigDecimal("2999.00"));
                prodStmt.setString(8, null);
                prodStmt.setTimestamp(9, now);
                prodStmt.setTimestamp(10, now);
                prodStmt.executeUpdate();
            }
        }

        // 2. Apply V4 migration on top of V3 and existing data
        Flyway v4Flyway = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .load();
        var v4Result = v4Flyway.migrate();
        assertTrue(v4Result.success, "V4 migration must succeed");
        assertEquals(1, v4Result.migrationsExecuted, "Must execute V4 migration");
        assertEquals("4", v4Flyway.info().current().getVersion().getVersion(), "Schema version must be 4");

        // 3. Verify products.image_public_id metadata in information_schema.columns
        try (Connection conn = getConnection()) {
            try (PreparedStatement colStmt = conn.prepareStatement(
                    "SELECT data_type, character_maximum_length, is_nullable " +
                    "FROM information_schema.columns " +
                    "WHERE table_schema = 'public' AND table_name = 'products' AND column_name = 'image_public_id'")) {
                try (ResultSet rs = colStmt.executeQuery()) {
                    assertTrue(rs.next(), "Column products.image_public_id must exist");
                    assertEquals("character varying", rs.getString("data_type"));
                    assertEquals(255, rs.getInt("character_maximum_length"));
                    assertEquals("YES", rs.getString("is_nullable"));
                }
            }

            // 4. Verify existing product row remains valid with image_public_id = NULL
            try (PreparedStatement rowStmt = conn.prepareStatement(
                    "SELECT sku, name, price, image_url, image_public_id FROM products WHERE id = ?")) {
                rowStmt.setObject(1, existingProductId);
                try (ResultSet rs = rowStmt.executeQuery()) {
                    assertTrue(rs.next(), "Existing pre-V4 product row must still exist");
                    assertEquals("V4-EXISTING-01", rs.getString("sku"));
                    assertEquals("Existing Pre-V4 Product", rs.getString("name"));
                    assertEquals(0, new BigDecimal("2999.00").compareTo(rs.getBigDecimal("price")));
                    assertNull(rs.getString("image_url"));
                    assertNull(rs.getString("image_public_id"), "Existing product image_public_id must default to NULL");
                }
            }
        }
    }
}
