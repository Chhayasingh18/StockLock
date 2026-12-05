package com.stocklock.product;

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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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

    @BeforeEach
    void setUp() {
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
                "Regular Customer",
                UserRole.CUSTOMER
        );
        customer = userAccountRepository.save(customer);
        customerToken = jwtTokenProvider.generateToken(customer.getId(), customer.getEmail(), customer.getRole());
    }

    // =========================================================================
    // PUBLIC CUSTOMER ENDPOINT TESTS
    // =========================================================================

    @Test
    @DisplayName("1. Public product listing returns active products with pagination")
    void publicProductListingReturnsActiveProducts() throws Exception {
        Product p1 = new Product(sellerA, "SKU-001", "Wireless Mouse", "Ergonomic mouse", "Electronics", new BigDecimal("29.99"), "https://images.example.com/mouse.jpg");
        Product p2 = new Product(sellerA, "SKU-002", "Mechanical Keyboard", "RGB keyboard", "Electronics", new BigDecimal("89.99"), "https://images.example.com/kb.jpg");
        Product p3 = new Product(sellerA, "SKU-003", "Old Monitor", "Discontinued", "Electronics", new BigDecimal("149.99"), null);
        p3.setActive(false);

        productRepository.save(p1);
        productRepository.save(p2);
        productRepository.save(p3);

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content[0].active", is(true)))
                .andExpect(jsonPath("$.content[1].active", is(true)));
    }

    @Test
    @DisplayName("2. Public product detail returns active product by ID")
    void publicProductDetailReturnsActiveProduct() throws Exception {
        Product p = new Product(sellerA, "SKU-DETAIL", "Gaming Headset", "Noise-cancelling", "Audio", new BigDecimal("59.99"), "https://images.example.com/headset.jpg");
        Product saved = productRepository.save(p);

        mockMvc.perform(get("/api/v1/products/{id}", saved.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(saved.getId().toString())))
                .andExpect(jsonPath("$.sku", is("SKU-DETAIL")))
                .andExpect(jsonPath("$.name", is("Gaming Headset")))
                .andExpect(jsonPath("$.price", is(59.99)))
                .andExpect(jsonPath("$.sellerName", is("Seller Alpha")));
    }

    @Test
    @DisplayName("3. Public product detail returns 404 for inactive product")
    void publicProductDetailReturns404ForInactiveProduct() throws Exception {
        Product p = new Product(sellerA, "SKU-INACTIVE", "Hidden Product", "Not visible", "Misc", new BigDecimal("19.99"), null);
        p.setActive(false);
        Product saved = productRepository.save(p);

        mockMvc.perform(get("/api/v1/products/{id}", saved.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Not Found")));
    }

    @Test
    @DisplayName("4. Public product detail returns 404 for nonexistent product")
    void publicProductDetailReturns404ForNonexistent() throws Exception {
        mockMvc.perform(get("/api/v1/products/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Not Found")));
    }

    @Test
    @DisplayName("5. Public product listing supports search by name and category filtering")
    void publicProductListingSupportsFiltering() throws Exception {
        Product p1 = new Product(sellerA, "SKU-L1", "Dell XPS Laptop", "Ultrabook", "Computers", new BigDecimal("1299.99"), null);
        Product p2 = new Product(sellerA, "SKU-L2", "Apple MacBook Pro Laptop", "M3 Laptop", "Computers", new BigDecimal("1999.99"), null);
        Product p3 = new Product(sellerA, "SKU-B1", "Java Programming Book", "Learning Java", "Books", new BigDecimal("49.99"), null);

        productRepository.save(p1);
        productRepository.save(p2);
        productRepository.save(p3);

        // Search by name "Laptop"
        mockMvc.perform(get("/api/v1/products")
                        .param("name", "Laptop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements", is(2)));

        // Filter by category "Books"
        mockMvc.perform(get("/api/v1/products")
                        .param("category", "Books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name", is("Java Programming Book")));
    }

    // =========================================================================
    // SELLER PRODUCT MANAGEMENT TESTS
    // =========================================================================

    @Test
    @DisplayName("6. Seller creates product successfully with 201 Created")
    void sellerCreatesProductSuccessfully() throws Exception {
        String json = """
                {
                    "sku": "PROD-CREATE-1",
                    "name": "Smart Watch",
                    "description": "Fitness tracking smart watch",
                    "category": "Wearables",
                    "price": 199.99,
                    "imageUrl": "https://images.example.com/watch.jpg"
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.sellerId", is(sellerA.getId().toString())))
                .andExpect(jsonPath("$.sellerName", is("Seller Alpha")))
                .andExpect(jsonPath("$.sku", is("PROD-CREATE-1")))
                .andExpect(jsonPath("$.name", is("Smart Watch")))
                .andExpect(jsonPath("$.price", is(199.99)))
                .andExpect(jsonPath("$.active", is(true)));
    }

    @Test
    @DisplayName("7. Duplicate SKU for the same seller returns 409 Conflict")
    void duplicateSkuForSameSellerReturns409() throws Exception {
        Product p = new Product(sellerA, "DUPLICATE-SKU", "Item 1", "Desc", "Cat", new BigDecimal("10.00"), null);
        productRepository.save(p);

        String json = """
                {
                    "sku": "DUPLICATE-SKU",
                    "name": "Item 2",
                    "description": "Another item",
                    "category": "Cat",
                    "price": 15.00
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", is("Conflict")))
                .andExpect(jsonPath("$.message", containsString("SKU already exists")));
    }

    @Test
    @DisplayName("8. Different sellers can use the same SKU successfully")
    void differentSellersCanUseSameSku() throws Exception {
        Product p = new Product(sellerA, "SHARED-SKU", "Seller A Item", "Desc", "Cat", new BigDecimal("10.00"), null);
        productRepository.save(p);

        String json = """
                {
                    "sku": "SHARED-SKU",
                    "name": "Seller B Item",
                    "description": "Different seller same SKU",
                    "category": "Cat",
                    "price": 20.00
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sellerId", is(sellerB.getId().toString())));
    }

    @Test
    @DisplayName("9. Invalid product data returns 400 Bad Request")
    void invalidProductDataReturns400() throws Exception {
        String invalidJson = """
                {
                    "sku": "",
                    "name": "",
                    "category": "",
                    "price": -5.00
                }
                """;

        mockMvc.perform(post("/api/v1/seller/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")))
                .andExpect(jsonPath("$.details", notNullValue()));
    }

    @Test
    @DisplayName("10. Seller updates product fields successfully")
    void sellerUpdatesProductSuccessfully() throws Exception {
        Product p = new Product(sellerA, "UPDATE-SKU", "Old Name", "Old Desc", "Old Cat", new BigDecimal("50.00"), null);
        Product saved = productRepository.save(p);

        String updateJson = """
                {
                    "sku": "UPDATE-SKU-NEW",
                    "name": "Updated Name",
                    "description": "Updated Desc",
                    "category": "Updated Cat",
                    "price": 75.00,
                    "imageUrl": "https://images.example.com/new.jpg"
                }
                """;

        mockMvc.perform(put("/api/v1/seller/products/{id}", saved.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku", is("UPDATE-SKU-NEW")))
                .andExpect(jsonPath("$.name", is("Updated Name")))
                .andExpect(jsonPath("$.price", is(75.00)))
                .andExpect(jsonPath("$.sellerId", is(sellerA.getId().toString())));
    }

    @Test
    @DisplayName("11. Seller product status toggle (PATCH)")
    void sellerTogglesProductStatus() throws Exception {
        Product p = new Product(sellerA, "STATUS-SKU", "Item", "Desc", "Cat", new BigDecimal("25.00"), null);
        Product saved = productRepository.save(p);

        String patchJson = """
                {
                    "active": false
                }
                """;

        mockMvc.perform(patch("/api/v1/seller/products/{id}/status", saved.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(patchJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active", is(false)));
    }

    @Test
    @DisplayName("12. Seller soft-deactivates product (DELETE)")
    void sellerSoftDeactivatesProduct() throws Exception {
        Product p = new Product(sellerA, "DELETE-SKU", "To Delete", "Desc", "Cat", new BigDecimal("30.00"), null);
        Product saved = productRepository.save(p);

        mockMvc.perform(delete("/api/v1/seller/products/{id}", saved.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isNoContent());

        Product reloaded = productRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.isActive()).isFalse();
    }

    // =========================================================================
    // AUTHORIZATION & OWNERSHIP SECURITY TESTS
    // =========================================================================

    @Test
    @DisplayName("13. Unauthenticated access to seller endpoints returns 401 Unauthorized")
    void unauthenticatedAccessBlocked() throws Exception {
        mockMvc.perform(get("/api/v1/seller/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }

    @Test
    @DisplayName("14. Customer role accessing seller endpoints returns 403 Forbidden")
    void customerRoleBlockedFromSellerEndpoints() throws Exception {
        mockMvc.perform(get("/api/v1/seller/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("Forbidden")));
    }

    @Test
    @DisplayName("15. Seller A is blocked from accessing Seller B's product detail (403 Forbidden)")
    void sellerBlockedFromOtherSellerProduct() throws Exception {
        Product sellerBProduct = new Product(sellerB, "SELLER-B-SKU", "Seller B Product", "Desc", "Cat", new BigDecimal("100.00"), null);
        Product saved = productRepository.save(sellerBProduct);

        mockMvc.perform(get("/api/v1/seller/products/{id}", saved.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("Forbidden")));
    }

    @Test
    @DisplayName("16. Seller A is blocked from updating Seller B's product (403 Forbidden)")
    void sellerBlockedFromUpdatingOtherSellerProduct() throws Exception {
        Product sellerBProduct = new Product(sellerB, "SELLER-B-SKU2", "Seller B Product 2", "Desc", "Cat", new BigDecimal("100.00"), null);
        Product saved = productRepository.save(sellerBProduct);

        String updateJson = """
                {
                    "sku": "HACKED-SKU",
                    "name": "Hacked Name",
                    "category": "Cat",
                    "price": 1.00
                }
                """;

        mockMvc.perform(put("/api/v1/seller/products/{id}", saved.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateJson))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("Forbidden")));
    }

    @Test
    @DisplayName("17. Seller A is blocked from deleting Seller B's product (403 Forbidden)")
    void sellerBlockedFromDeletingOtherSellerProduct() throws Exception {
        Product sellerBProduct = new Product(sellerB, "SELLER-B-SKU3", "Seller B Product 3", "Desc", "Cat", new BigDecimal("100.00"), null);
        Product saved = productRepository.save(sellerBProduct);

        mockMvc.perform(delete("/api/v1/seller/products/{id}", saved.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("Forbidden")));
    }

    @Test
    @DisplayName("18. Seller listing returns only their own products")
    void sellerListingReturnsOnlyOwnProducts() throws Exception {
        Product pA1 = new Product(sellerA, "A-1", "Prod A1", "Desc", "Cat", new BigDecimal("10.00"), null);
        Product pA2 = new Product(sellerA, "A-2", "Prod A2", "Desc", "Cat", new BigDecimal("20.00"), null);
        Product pB1 = new Product(sellerB, "B-1", "Prod B1", "Desc", "Cat", new BigDecimal("30.00"), null);

        productRepository.save(pA1);
        productRepository.save(pA2);
        productRepository.save(pB1);

        mockMvc.perform(get("/api/v1/seller/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content[0].sellerId", is(sellerA.getId().toString())))
                .andExpect(jsonPath("$.content[1].sellerId", is(sellerA.getId().toString())));
    }

    private static org.assertj.core.api.AbstractBooleanAssert<?> assertThat(boolean actual) {
        return org.assertj.core.api.Assertions.assertThat(actual);
    }
}
