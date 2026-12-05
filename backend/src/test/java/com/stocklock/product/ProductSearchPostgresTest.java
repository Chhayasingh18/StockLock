package com.stocklock.product;

import com.stocklock.product.entity.Product;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@DisplayName("PostgreSQL Product Search & Category Filter Integration Test")
class ProductSearchPostgresTest {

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
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:stocklock_prod_search;MODE=PostgreSQL");
            registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            registry.add("spring.flyway.enabled", () -> "false");
            registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        }
        registry.add("stocklock.security.jwt.secret",
                () -> "U3RvY2tMb2NrVGVzdFNlY3JldEtleUZvckp3dEF1dGhlbnRpY2F0aW9uT25seTI1Ng==");
        registry.add("stocklock.security.jwt.expiration-minutes", () -> "30");
        registry.add("stocklock.security.jwt.issuer", () -> "stocklock-api");
        registry.add("stocklock.expiration.scheduler.enabled", () -> "false");
    }

    @AfterAll
    static void tearDownAll() {
        if (postgresContainer != null && postgresContainer.isRunning()) {
            postgresContainer.stop();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        UserAccount seller = userAccountRepository.save(
                new UserAccount("pg.seller@stocklock.test", passwordEncoder.encode("Secret123!"), "PG Seller", UserRole.SELLER)
        );

        productRepository.save(new Product(
                seller, "PG-KB-01", "Mechanical Keyboard Pro", "RGB tactile keyboard",
                "Electronics", new BigDecimal("4999.00"), null));

        productRepository.save(new Product(
                seller, "PG-KB-02", "Wireless Keyboard Mini", "Compact Bluetooth keyboard",
                "Accessories", new BigDecimal("2499.00"), null));

        productRepository.save(new Product(
                seller, "PG-SPEC-01", "100% Pure Copper Bottle_Edition", "Special wildcard chars",
                "Home", new BigDecimal("899.00"), null));

        Product inactive = new Product(
                seller, "PG-KB-OFF", "Inactive Keyboard Draft", "Should not appear",
                "Electronics", new BigDecimal("1999.00"), null);
        inactive.setActive(false);
        productRepository.save(inactive);
    }

    @AfterEach
    void cleanUp() {
        productRepository.deleteAll();
        userAccountRepository.deleteAll();
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("1. No filters returns paginated active catalog excluding inactive products")
    void noFiltersReturnsActiveCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "price,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].sku", is("PG-SPEC-01")))
                .andExpect(jsonPath("$.content[1].sku", is("PG-KB-02")));
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("2. Search-only filter works on PostgreSQL without HTTP 500")
    void searchOnlyWorksOnPostgres() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("search", "Keyboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content[*].sku", containsInAnyOrder("PG-KB-01", "PG-KB-02")));
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("3. Category-only filter works on PostgreSQL (case-insensitive)")
    void categoryOnlyWorksOnPostgres() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("category", "electronics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].sku", is("PG-KB-01")));
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("4. Combined search and category filters narrow active results")
    void combinedSearchAndCategoryWorksOnPostgres() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("search", "keyboard")
                        .param("category", "Accessories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].sku", is("PG-KB-02")));
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("5. Mixed casing and spaces in search query match expected products")
    void mixedCasingAndSpacesWork() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("search", "  mEcHaNiCaL kEyBoArD  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].sku", is("PG-KB-01")));
    }

    @Test
    @EnabledIf("isDockerAvailable")
    @DisplayName("6. Special SQL wildcard characters (% and _) are escaped literally")
    void sqlWildcardCharactersAreEscaped() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .param("search", "100%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].sku", is("PG-SPEC-01")));

        mockMvc.perform(get("/api/v1/products")
                        .param("search", "Bottle_Edition"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].sku", is("PG-SPEC-01")));

        // Literal '_' must NOT act as single-char wildcard matching 'Keyboard Pro'
        mockMvc.perform(get("/api/v1/products")
                        .param("search", "Key_oard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(0)));
    }
}
