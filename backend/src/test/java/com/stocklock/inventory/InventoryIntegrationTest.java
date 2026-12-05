package com.stocklock.inventory;

import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.product.entity.Product;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.security.JwtTokenProvider;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InventoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private UserAccount sellerA;
    private UserAccount sellerB;
    private UserAccount customer;

    private String sellerAToken;
    private String sellerBToken;
    private String customerToken;

    private Product productA;
    private Product productB;

    @BeforeEach
    void setUp() {
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        sellerA = new UserAccount(
                "seller.a@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "Seller Alpha",
                UserRole.SELLER
        );
        sellerA = userAccountRepository.save(sellerA);
        sellerAToken = jwtTokenProvider.generateToken(sellerA.getId(), sellerA.getEmail(), sellerA.getRole());

        sellerB = new UserAccount(
                "seller.b@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "Seller Beta",
                UserRole.SELLER
        );
        sellerB = userAccountRepository.save(sellerB);
        sellerBToken = jwtTokenProvider.generateToken(sellerB.getId(), sellerB.getEmail(), sellerB.getRole());

        customer = new UserAccount(
                "customer@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "Customer Charlie",
                UserRole.CUSTOMER
        );
        customer = userAccountRepository.save(customer);
        customerToken = jwtTokenProvider.generateToken(customer.getId(), customer.getEmail(), customer.getRole());

        productA = new Product(sellerA, "SKU-A1", "Product A", "Description A", "Electronics", new BigDecimal("99.99"), null);
        productA = productRepository.save(productA);

        productB = new Product(sellerB, "SKU-B1", "Product B", "Description B", "Electronics", new BigDecimal("149.99"), null);
        productB = productRepository.save(productB);
    }

    // =========================================================================
    // 1. INVENTORY INITIALIZATION TESTS
    // =========================================================================

    @Test
    @DisplayName("1. Seller successfully initializes inventory")
    void sellerSuccessfullyInitializesInventory() throws Exception {
        String json = """
                {
                    "onHandQuantity": 100
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId", is(productA.getId().toString())))
                .andExpect(jsonPath("$.onHandQuantity", is(100)))
                .andExpect(jsonPath("$.reservedQuantity", is(0)))
                .andExpect(jsonPath("$.availableQuantity", is(100)))
                .andExpect(jsonPath("$.updatedAt", notNullValue()));

        Inventory inventory = inventoryRepository.findById(productA.getId()).orElseThrow();
        assertThat(inventory.getOnHandQuantity()).isEqualTo(100);
        assertThat(inventory.getReservedQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("2. Duplicate initialization returns 409 Conflict")
    void duplicateInitializationReturns409() throws Exception {
        Inventory existing = new Inventory(productA, 50, 0);
        inventoryRepository.save(existing);

        String json = """
                {
                    "onHandQuantity": 100
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", is("Conflict")));
    }

    @Test
    @DisplayName("3. Negative initial quantity is rejected with 400 Bad Request")
    void negativeInitialQuantityRejected() throws Exception {
        String json = """
                {
                    "onHandQuantity": -10
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")));
    }

    // =========================================================================
    // 2. SELLER INVENTORY RETRIEVAL TESTS
    // =========================================================================

    @Test
    @DisplayName("4. Seller retrieves their own inventory")
    void sellerRetrievesOwnInventory() throws Exception {
        Inventory inv = new Inventory(productA, 100, 15);
        inventoryRepository.save(inv);

        mockMvc.perform(get("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId", is(productA.getId().toString())))
                .andExpect(jsonPath("$.onHandQuantity", is(100)))
                .andExpect(jsonPath("$.reservedQuantity", is(15)))
                .andExpect(jsonPath("$.availableQuantity", is(85)))
                .andExpect(jsonPath("$.updatedAt", notNullValue()));
    }

    @Test
    @DisplayName("5. Seller cannot access another seller's inventory (403 Forbidden)")
    void sellerCannotAccessOtherSellerInventory() throws Exception {
        Inventory inv = new Inventory(productB, 100, 0);
        inventoryRepository.save(inv);

        mockMvc.perform(get("/api/v1/seller/products/{productId}/inventory", productB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("Forbidden")));
    }

    @Test
    @DisplayName("6. Customer cannot initialize inventory (403 Forbidden)")
    void customerCannotInitializeInventory() throws Exception {
        String json = """
                {
                    "onHandQuantity": 100
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("Forbidden")));
    }

    @Test
    @DisplayName("7. Unauthenticated user cannot initialize inventory (401 Unauthorized)")
    void unauthenticatedUserCannotInitializeInventory() throws Exception {
        String json = """
                {
                    "onHandQuantity": 100
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }

    // =========================================================================
    // 3. STOCK ADJUSTMENT TESTS
    // =========================================================================

    @Test
    @DisplayName("8. Positive stock adjustment succeeds (restock)")
    void positiveStockAdjustmentSucceeds() throws Exception {
        Inventory inv = new Inventory(productA, 100, 10);
        inventoryRepository.save(inv);

        String json = """
                {
                    "adjustmentQuantity": 50,
                    "reason": "Restock from distributor"
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory/adjust", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHandQuantity", is(150)))
                .andExpect(jsonPath("$.reservedQuantity", is(10)))
                .andExpect(jsonPath("$.availableQuantity", is(140)));

        Inventory updated = inventoryRepository.findById(productA.getId()).orElseThrow();
        assertThat(updated.getOnHandQuantity()).isEqualTo(150);
    }

    @Test
    @DisplayName("9. Safe negative adjustment succeeds")
    void safeNegativeAdjustmentSucceeds() throws Exception {
        Inventory inv = new Inventory(productA, 100, 20);
        inventoryRepository.save(inv);

        String json = """
                {
                    "adjustmentQuantity": -30,
                    "reason": "Damaged goods return"
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory/adjust", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHandQuantity", is(70)))
                .andExpect(jsonPath("$.reservedQuantity", is(20)))
                .andExpect(jsonPath("$.availableQuantity", is(50)));

        Inventory updated = inventoryRepository.findById(productA.getId()).orElseThrow();
        assertThat(updated.getOnHandQuantity()).isEqualTo(70);
    }

    @Test
    @DisplayName("10. Reduction below reserved quantity returns 409 Conflict")
    void reductionBelowReservedQuantityReturns409() throws Exception {
        Inventory inv = new Inventory(productA, 100, 40);
        inventoryRepository.save(inv);

        // Trying to reduce by 70 -> new onHand would be 30, but reserved is 40!
        String json = """
                {
                    "adjustmentQuantity": -70,
                    "reason": "Excessive reduction"
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory/adjust", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", is("Conflict")));
    }

    @Test
    @DisplayName("11. Zero adjustment is rejected with 400 Bad Request")
    void zeroAdjustmentRejected() throws Exception {
        Inventory inv = new Inventory(productA, 100, 0);
        inventoryRepository.save(inv);

        String json = """
                {
                    "adjustmentQuantity": 0,
                    "reason": "No-op adjustment"
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory/adjust", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")));
    }

    @Test
    @DisplayName("12. Invalid adjustment reason is rejected with 400 Bad Request")
    void invalidAdjustmentReasonRejected() throws Exception {
        Inventory inv = new Inventory(productA, 100, 0);
        inventoryRepository.save(inv);

        String json = """
                {
                    "adjustmentQuantity": 10,
                    "reason": ""
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory/adjust", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")));
    }

    // =========================================================================
    // 4. PUBLIC CUSTOMER STOCK AVAILABILITY TESTS
    // =========================================================================

    @Test
    @DisplayName("13. Public stock endpoint returns available quantity only (without token)")
    void publicStockReturnsAvailableQuantityOnly() throws Exception {
        Inventory inv = new Inventory(productA, 100, 15);
        inventoryRepository.save(inv);

        mockMvc.perform(get("/api/v1/products/{productId}/stock", productA.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId", is(productA.getId().toString())))
                .andExpect(jsonPath("$.availableQuantity", is(85)))
                .andExpect(jsonPath("$.inStock", is(true)))
                // Must NEVER leak onHandQuantity or reservedQuantity to customers
                .andExpect(jsonPath("$.onHandQuantity").doesNotExist())
                .andExpect(jsonPath("$.reservedQuantity").doesNotExist());
    }

    @Test
    @DisplayName("14. Public stock endpoint returns 404 for inactive products")
    void publicStockReturns404ForInactiveProducts() throws Exception {
        productA.setActive(false);
        productRepository.save(productA);

        Inventory inv = new Inventory(productA, 100, 0);
        inventoryRepository.save(inv);

        mockMvc.perform(get("/api/v1/products/{productId}/stock", productA.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Not Found")));
    }

    @Test
    @DisplayName("15. Public stock endpoint returns 404 for nonexistent products")
    void publicStockReturns404ForNonexistentProducts() throws Exception {
        mockMvc.perform(get("/api/v1/products/{productId}/stock", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Not Found")));
    }

    @Test
    @DisplayName("16. Missing inventory returns 404 Not Found")
    void missingInventoryReturns404() throws Exception {
        // productA exists, but has no inventory record
        mockMvc.perform(get("/api/v1/seller/products/{productId}/inventory", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Not Found")));

        mockMvc.perform(get("/api/v1/products/{productId}/stock", productA.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Not Found")));
    }

    @Test
    @DisplayName("17. Large adjustments cannot overflow or underflow quantities")
    void largeAdjustmentsCannotOverflowOrUnderflow() throws Exception {
        Inventory inv = new Inventory(productA, 100, 0);
        inventoryRepository.save(inv);

        // Huge positive adjustment causing overflow past Integer.MAX_VALUE
        String overflowJson = String.format("""
                {
                    "adjustmentQuantity": %d,
                    "reason": "Overflow attempt"
                }
                """, Integer.MAX_VALUE);

        mockMvc.perform(post("/api/v1/seller/products/{productId}/inventory/adjust", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overflowJson))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", is("Conflict")));
    }

    @Test
    @DisplayName("18. Public stock inStock is false when availableQuantity is zero")
    void publicStockInStockIsFalseWhenZero() throws Exception {
        Inventory inv = new Inventory(productA, 10, 10); // onHand 10, reserved 10 -> available 0
        inventoryRepository.save(inv);

        mockMvc.perform(get("/api/v1/products/{productId}/stock", productA.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity", is(0)))
                .andExpect(jsonPath("$.inStock", is(false)));
    }
}
