package com.stocklock.flashsale.controller;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
import com.stocklock.inventory.dto.InitializeInventoryRequest;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.inventory.service.InventoryService;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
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
@DisplayName("SellerFlashSaleCampaignController Integration Tests")
class SellerFlashSaleCampaignControllerIntegrationTest {

    private static final String BASE_URL = "/api/v1/seller/flash-sale/campaigns";

    @Autowired private MockMvc mockMvc;
    @Autowired private FlashSaleCampaignService campaignService;
    @Autowired private FlashSaleCampaignRepository campaignRepository;
    @Autowired private FlashSaleReservationRepository reservationRepository;
    @Autowired private FlashSaleCustomerCounterRepository counterRepository;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private InventoryService inventoryService;
    @Autowired private ProductRepository productRepository;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    private UserAccount sellerA;
    private UserAccount sellerB;
    private UserAccount customer;
    private String sellerAToken;
    private String sellerBToken;
    private String customerToken;
    private Product productA;
    private Product productB;

    private Instant startsAt;
    private Instant endsAt;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        counterRepository.deleteAll();
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        sellerA = userAccountRepository.save(new UserAccount(
                "seller.a@stocklock.io", passwordEncoder.encode("Password123!"), "Seller Alpha", UserRole.SELLER));
        sellerAToken = jwtTokenProvider.generateToken(sellerA.getId(), sellerA.getEmail(), sellerA.getRole());

        sellerB = userAccountRepository.save(new UserAccount(
                "seller.b@stocklock.io", passwordEncoder.encode("Password123!"), "Seller Beta", UserRole.SELLER));
        sellerBToken = jwtTokenProvider.generateToken(sellerB.getId(), sellerB.getEmail(), sellerB.getRole());

        customer = userAccountRepository.save(new UserAccount(
                "customer@stocklock.io", passwordEncoder.encode("Password123!"), "Customer One", UserRole.CUSTOMER));
        customerToken = jwtTokenProvider.generateToken(customer.getId(), customer.getEmail(), customer.getRole());

        productA = productRepository.save(new Product(
                sellerA, "SKU-SELL-A", "Alpha Widget", "Desc A", "Tech", new BigDecimal("50.00"), null));
        productB = productRepository.save(new Product(
                sellerB, "SKU-SELL-B", "Beta Widget", "Desc B", "Tech", new BigDecimal("60.00"), null));

        inventoryService.initializeInventory(sellerA.getId(), productA.getId(), new InitializeInventoryRequest(100));
        inventoryService.initializeInventory(sellerB.getId(), productB.getId(), new InitializeInventoryRequest(100));

        startsAt = Instant.now().plus(1, ChronoUnit.HOURS);
        endsAt = Instant.now().plus(5, ChronoUnit.HOURS);
    }

    private String createCampaignJson(UUID productId, String name, String price, int qty, int limit, String idemKey) {
        return """
                {
                  "productId": "%s",
                  "name": "%s",
                  "description": "Flash sale description",
                  "campaignPrice": %s,
                  "requestedQuantity": %d,
                  "perCustomerLimit": %d,
                  "idempotencyKey": "%s",
                  "startsAt": "%s",
                  "endsAt": "%s"
                }
                """.formatted(productId, name, price, qty, limit, idemKey, startsAt, endsAt);
    }

    // =========================================================================
    // CREATE & LIST & GET
    // =========================================================================

    @Test
    @DisplayName("POST / — authenticated seller creates campaign (201) without exposing idempotencyKey")
    void createCampaign_success() throws Exception {
        String body = createCampaignJson(productA.getId(), "Midnight Sale", "19.99", 25, 2, "idem-create-01");

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.sellerId", is(sellerA.getId().toString())))
                .andExpect(jsonPath("$.sellerName", is("Seller Alpha")))
                .andExpect(jsonPath("$.productId", is(productA.getId().toString())))
                .andExpect(jsonPath("$.productSku", is("SKU-SELL-A")))
                .andExpect(jsonPath("$.name", is("Midnight Sale")))
                .andExpect(jsonPath("$.campaignPrice", is(19.99)))
                .andExpect(jsonPath("$.requestedQuantity", is(25)))
                .andExpect(jsonPath("$.perCustomerLimit", is(2)))
                .andExpect(jsonPath("$.status", is("DRAFT")))
                .andExpect(jsonPath("$.idempotencyKey").doesNotExist());
    }

    @Test
    @DisplayName("POST / — zero-price campaign is supported (201)")
    void createCampaign_zeroPriceSupported() throws Exception {
        String body = createCampaignJson(productA.getId(), "Free Promo", "0.00", 10, 1, "idem-zero-01");

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignPrice", is(0.0)));
    }

    @Test
    @DisplayName("POST / — duplicate idempotencyKey returns 409 Conflict")
    void createCampaign_duplicateIdempotencyKeyReturns409() throws Exception {
        String body = createCampaignJson(productA.getId(), "Sale 1", "10.00", 10, 1, "dup-idem-01");

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.error", is("Conflict")));
    }

    @Test
    @DisplayName("POST / — invalid DTO returns 400 Bad Request with validation details")
    void createCampaign_invalidDtoReturns400() throws Exception {
        String invalidBody = """
                {
                  "productId": "%s",
                  "name": "",
                  "campaignPrice": -1.00,
                  "requestedQuantity": 0,
                  "perCustomerLimit": 0,
                  "idempotencyKey": "",
                  "startsAt": "%s",
                  "endsAt": "%s"
                }
                """.formatted(productA.getId(), startsAt, endsAt);

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.message", is("Validation failed")))
                .andExpect(jsonPath("$.details", notNullValue()));
    }

    @Test
    @DisplayName("GET / — returns paginated campaigns restricted to authenticated seller")
    void listSellerCampaigns_paginatedAndIsolated() throws Exception {
        campaignService.createCampaign(sellerA.getId(), productA.getId(), "Alpha 1", null,
                new BigDecimal("10.00"), 10, 1, "a-1", startsAt, endsAt);
        campaignService.createCampaign(sellerA.getId(), productA.getId(), "Alpha 2", null,
                new BigDecimal("20.00"), 20, 2, "a-2", startsAt, endsAt);
        campaignService.createCampaign(sellerA.getId(), productA.getId(), "Alpha 3", null,
                new BigDecimal("30.00"), 30, 3, "a-3", startsAt, endsAt);
        campaignService.createCampaign(sellerB.getId(), productB.getId(), "Beta Only", null,
                new BigDecimal("40.00"), 10, 1, "b-1", startsAt, endsAt);

        mockMvc.perform(get(BASE_URL)
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "name,asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].name", is("Alpha 1")))
                .andExpect(jsonPath("$.content[1].name", is("Alpha 2")))
                .andExpect(jsonPath("$.content[0].idempotencyKey").doesNotExist())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(2)))
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.first", is(true)))
                .andExpect(jsonPath("$.last", is(false)));
    }

    @Test
    @DisplayName("GET /{id} — seller can retrieve own campaign; non-existent returns 404")
    void getSellerCampaign_ownAndNotFound() throws Exception {
        FlashSaleCampaign created = campaignService.createCampaign(
                sellerA.getId(), productA.getId(), "Own Sale", null,
                new BigDecimal("15.00"), 15, 2, "own-1", startsAt, endsAt);

        mockMvc.perform(get(BASE_URL + "/" + created.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(created.getId().toString())))
                .andExpect(jsonPath("$.name", is("Own Sale")))
                .andExpect(jsonPath("$.idempotencyKey").doesNotExist());

        mockMvc.perform(get(BASE_URL + "/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));
    }

    // =========================================================================
    // LIFECYCLE ENDPOINTS
    // =========================================================================

    @Test
    @DisplayName("Lifecycle: schedule -> activate -> cancel updates status and inventory")
    void lifecycle_scheduleActivateCancel() throws Exception {
        FlashSaleCampaign campaign = campaignService.createCampaign(
                sellerA.getId(), productA.getId(), "Lifecycle Cancel", null,
                new BigDecimal("12.00"), 30, 2, "life-cancel", startsAt, endsAt);

        mockMvc.perform(post(BASE_URL + "/" + campaign.getId() + "/schedule")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("SCHEDULED")));

        mockMvc.perform(post(BASE_URL + "/" + campaign.getId() + "/activate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andExpect(jsonPath("$.allocatedTotalQuantity", is(30)))
                .andExpect(jsonPath("$.allocatedRemainingQuantity", is(30)));

        Inventory reservedInv = inventoryRepository.findByProductId(productA.getId()).orElseThrow();
        assertThat(reservedInv.getReservedQuantity()).isEqualTo(30);

        mockMvc.perform(post(BASE_URL + "/" + campaign.getId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")))
                .andExpect(jsonPath("$.releasedQuantity", is(30)))
                .andExpect(jsonPath("$.allocatedRemainingQuantity", is(0)));

        Inventory releasedInv = inventoryRepository.findByProductId(productA.getId()).orElseThrow();
        assertThat(releasedInv.getReservedQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("Lifecycle: activate -> end transitions to ENDED and releases inventory; invalid state returns 409")
    void lifecycle_activateEndAndInvalidState() throws Exception {
        FlashSaleCampaign campaign = campaignService.createCampaign(
                sellerA.getId(), productA.getId(), "Lifecycle End", null,
                new BigDecimal("12.00"), 20, 2, "life-end", startsAt, endsAt);

        // Ending a DRAFT campaign must return 409 Conflict without leaking internal details
        mockMvc.perform(post(BASE_URL + "/" + campaign.getId() + "/end")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.error", is("Conflict")));

        mockMvc.perform(post(BASE_URL + "/" + campaign.getId() + "/activate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ACTIVE")));

        mockMvc.perform(post(BASE_URL + "/" + campaign.getId() + "/end")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ENDED")))
                .andExpect(jsonPath("$.releasedQuantity", is(20)));

        FlashSaleCampaign refreshed = campaignRepository.findById(campaign.getId()).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(CampaignStatus.ENDED);
    }

    // =========================================================================
    // SECURITY & OWNERSHIP ENFORCEMENT
    // =========================================================================

    @Test
    @DisplayName("Cross-seller isolation: Seller A cannot create on Seller B product or read/modify Seller B campaign")
    void crossSellerIsolation_returns403() throws Exception {
        String crossProductBody = createCampaignJson(productB.getId(), "Cross Sale", "10.00", 10, 1, "cross-1");
        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(crossProductBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", is("Access is denied")));

        FlashSaleCampaign sellerBCampaign = campaignService.createCampaign(
                sellerB.getId(), productB.getId(), "Seller B Sale", null,
                new BigDecimal("25.00"), 10, 1, "sb-1", startsAt, endsAt);

        mockMvc.perform(get(BASE_URL + "/" + sellerBCampaign.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL + "/" + sellerBCampaign.getId() + "/schedule")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL + "/" + sellerBCampaign.getId() + "/activate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL + "/" + sellerBCampaign.getId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL + "/" + sellerBCampaign.getId() + "/end")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Authorization: CUSTOMER gets 403 and unauthenticated gets 401")
    void roleAndAuthEnforcement() throws Exception {
        String body = createCampaignJson(productA.getId(), "Auth Test", "10.00", 10, 1, "auth-1");

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isUnauthorized());
    }
}
