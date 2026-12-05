package com.stocklock.flashsale.controller;

import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounter;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
import com.stocklock.flashsale.service.FlashSaleReservationService;
import com.stocklock.inventory.dto.InitializeInventoryRequest;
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
@DisplayName("CustomerFlashSaleReservationController Integration Tests")
class CustomerFlashSaleReservationControllerIntegrationTest {

    private static final String BASE_URL = "/api/v1/customer/flash-sales/reservations";

    @Autowired private MockMvc mockMvc;
    @Autowired private FlashSaleCampaignService campaignService;
    @Autowired private FlashSaleReservationService reservationService;
    @Autowired private FlashSaleCampaignRepository campaignRepository;
    @Autowired private FlashSaleReservationRepository reservationRepository;
    @Autowired private FlashSaleCustomerCounterRepository counterRepository;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private InventoryService inventoryService;
    @Autowired private ProductRepository productRepository;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    private UserAccount seller;
    private UserAccount customerA;
    private UserAccount customerB;
    private String sellerToken;
    private String customerAToken;
    private String customerBToken;
    private FlashSaleCampaign activeCampaign;
    private FlashSaleCampaign secondCampaign;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        counterRepository.deleteAll();
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        seller = userAccountRepository.save(new UserAccount(
                "res-seller@stocklock.io", passwordEncoder.encode("Password123!"), "Seller One", UserRole.SELLER));
        sellerToken = jwtTokenProvider.generateToken(seller.getId(), seller.getEmail(), seller.getRole());

        customerA = userAccountRepository.save(new UserAccount(
                "res-cust-a@stocklock.io", passwordEncoder.encode("Password123!"), "Customer A", UserRole.CUSTOMER));
        customerAToken = jwtTokenProvider.generateToken(customerA.getId(), customerA.getEmail(), customerA.getRole());

        customerB = userAccountRepository.save(new UserAccount(
                "res-cust-b@stocklock.io", passwordEncoder.encode("Password123!"), "Customer B", UserRole.CUSTOMER));
        customerBToken = jwtTokenProvider.generateToken(customerB.getId(), customerB.getEmail(), customerB.getRole());

        Product product = productRepository.save(new Product(
                seller, "SKU-RES-CTRL", "Flash Widget", "Desc", "Tech", new BigDecimal("50.00"), null));
        inventoryService.initializeInventory(seller.getId(), product.getId(), new InitializeInventoryRequest(200));

        Instant startsAt = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(4, ChronoUnit.HOURS);

        activeCampaign = campaignService.createCampaign(
                seller.getId(), product.getId(), "Flash Sale One", "Desc 1",
                new BigDecimal("25.00"), 50, 5, "camp-res-1", startsAt, endsAt);
        activeCampaign = campaignService.activateCampaign(seller.getId(), activeCampaign.getId());

        secondCampaign = campaignService.createCampaign(
                seller.getId(), product.getId(), "Flash Sale Two", "Desc 2",
                new BigDecimal("30.00"), 50, 5, "camp-res-2", startsAt, endsAt);
        secondCampaign = campaignService.activateCampaign(seller.getId(), secondCampaign.getId());
    }

    private String createReservationJson(UUID campaignId, int quantity, String idempotencyKey) {
        return """
                {
                  "campaignId": "%s",
                  "quantity": %d,
                  "idempotencyKey": "%s"
                }
                """.formatted(campaignId, quantity, idempotencyKey);
    }

    // =========================================================================
    // CREATE & IDEMPOTENCY
    // =========================================================================

    @Test
    @DisplayName("POST / — creates reservation (201), replays identical payload (200), conflicts on different payload (409)")
    void createReservation_idempotencyContract() throws Exception {
        String body = createReservationJson(activeCampaign.getId(), 2, "cust-idem-001");

        // First creation -> 201 Created
        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.campaignId", is(activeCampaign.getId().toString())))
                .andExpect(jsonPath("$.campaignName", is("Flash Sale One")))
                .andExpect(jsonPath("$.customerId", is(customerA.getId().toString())))
                .andExpect(jsonPath("$.quantity", is(2)))
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.expiresAt", notNullValue()))
                .andExpect(jsonPath("$.idempotencyKey").doesNotExist())
                .andExpect(jsonPath("$.pendingQuantity").doesNotExist())
                .andExpect(jsonPath("$.allocatedRemainingQuantity").doesNotExist());

        // Same key + same payload replay -> 200 OK
        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity", is(2)))
                .andExpect(jsonPath("$.status", is("PENDING")));

        // Verify no double reservation occurred
        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(2);

        // Same key + different quantity -> 409 Conflict
        String conflictingQty = createReservationJson(activeCampaign.getId(), 3, "cust-idem-001");
        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conflictingQty))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.error", is("Conflict")));

        // Same key + different campaign -> 409 Conflict
        String conflictingCampaign = createReservationJson(secondCampaign.getId(), 2, "cust-idem-001");
        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conflictingCampaign))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));
    }

    @Test
    @DisplayName("POST / — ignores any client-supplied customerId and uses authenticated principal")
    void createReservation_ignoresClientCustomerId() throws Exception {
        String bodyWithSpoofedCustomer = """
                {
                  "campaignId": "%s",
                  "customerId": "%s",
                  "quantity": 1,
                  "idempotencyKey": "spoof-idem-01"
                }
                """.formatted(activeCampaign.getId(), customerB.getId());

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWithSpoofedCustomer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId", is(customerA.getId().toString())));
    }

    @Test
    @DisplayName("POST / — invalid quantities and missing fields return 400 Bad Request")
    void createReservation_validationErrors() throws Exception {
        String invalidBody = """
                {
                  "campaignId": null,
                  "quantity": 0,
                  "idempotencyKey": ""
                }
                """;

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.message", is("Validation failed")))
                .andExpect(jsonPath("$.details", notNullValue()));
    }

    // =========================================================================
    // PAGINATION & GET
    // =========================================================================

    @Test
    @DisplayName("GET / and GET /{id} — paginated and isolated to authenticated customer")
    void listAndGetReservations_paginatedAndIsolated() throws Exception {
        FlashSaleReservation r1 = reservationService.createReservation(customerA.getId(), activeCampaign.getId(), 1, "ca-1");
        FlashSaleReservation r2 = reservationService.createReservation(customerA.getId(), activeCampaign.getId(), 2, "ca-2");
        reservationService.createReservation(customerA.getId(), secondCampaign.getId(), 3, "ca-3");
        reservationService.createReservation(customerB.getId(), activeCampaign.getId(), 1, "cb-1");

        mockMvc.perform(get(BASE_URL)
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "quantity,asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].id", is(r1.getId().toString())))
                .andExpect(jsonPath("$.content[1].id", is(r2.getId().toString())))
                .andExpect(jsonPath("$.content[0].idempotencyKey").doesNotExist())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(2)))
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.first", is(true)))
                .andExpect(jsonPath("$.last", is(false)));

        mockMvc.perform(get(BASE_URL + "/" + r1.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(r1.getId().toString())))
                .andExpect(jsonPath("$.customerId", is(customerA.getId().toString())))
                .andExpect(jsonPath("$.idempotencyKey").doesNotExist());
    }

    // =========================================================================
    // CONFIRM & CANCEL & EXPIRY
    // =========================================================================

    @Test
    @DisplayName("POST /{id}/confirm — confirms reservation and supports idempotent retry (200)")
    void confirmReservation_andIdempotentRetry() throws Exception {
        FlashSaleReservation r = reservationService.createReservation(customerA.getId(), activeCampaign.getId(), 2, "conf-1");

        mockMvc.perform(post(BASE_URL + "/" + r.getId() + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CONFIRMED")));

        // Idempotent retry
        mockMvc.perform(post(BASE_URL + "/" + r.getId() + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CONFIRMED")));

        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getSoldQuantity()).isEqualTo(2);
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
        assertThat(refreshed.getAllocatedRemainingQuantity()).isEqualTo(48);
    }

    @Test
    @DisplayName("POST /{id}/cancel — cancels reservation, updates accounting, and supports idempotent retry (200)")
    void cancelReservation_andIdempotentRetry() throws Exception {
        FlashSaleReservation r = reservationService.createReservation(customerA.getId(), activeCampaign.getId(), 2, "canc-1");

        mockMvc.perform(post(BASE_URL + "/" + r.getId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")));

        // Idempotent retry
        mockMvc.perform(post(BASE_URL + "/" + r.getId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")));

        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);
        FlashSaleCustomerCounter counter = counterRepository
                .findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customerA.getId()).orElseThrow();
        assertThat(counter.getReservedQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("POST /{id}/confirm — expired reservation returns 409 and preserves inline expiration accounting")
    void confirmReservation_expiredPreservesInlineExpiration() throws Exception {
        FlashSaleReservation r = reservationService.createReservation(customerA.getId(), activeCampaign.getId(), 2, "exp-conf-1");
        r.setExpiresAt(Instant.now().minusSeconds(60));
        reservationRepository.saveAndFlush(r);

        mockMvc.perform(post(BASE_URL + "/" + r.getId() + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));

        FlashSaleReservation expired = reservationRepository.findById(r.getId()).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        FlashSaleCampaign refreshed = campaignRepository.findById(activeCampaign.getId()).orElseThrow();
        assertThat(refreshed.getPendingQuantity()).isEqualTo(0);

        FlashSaleCustomerCounter counter = counterRepository
                .findByIdCampaignIdAndIdCustomerId(activeCampaign.getId(), customerA.getId()).orElseThrow();
        assertThat(counter.getReservedQuantity()).isEqualTo(0);
    }

    // =========================================================================
    // OWNERSHIP & ROLE AUTHORIZATION
    // =========================================================================

    @Test
    @DisplayName("Cross-customer isolation: Customer A cannot read, confirm, or cancel Customer B's reservation")
    void crossCustomerIsolation_returns403() throws Exception {
        FlashSaleReservation custBReservation = reservationService.createReservation(
                customerB.getId(), activeCampaign.getId(), 1, "cb-own-1");

        mockMvc.perform(get(BASE_URL + "/" + custBReservation.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", is("Access is denied")));

        mockMvc.perform(post(BASE_URL + "/" + custBReservation.getId() + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL + "/" + custBReservation.getId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Authorization: SELLER gets 403 and unauthenticated gets 401")
    void roleAndAuthEnforcement() throws Exception {
        String body = createReservationJson(activeCampaign.getId(), 1, "auth-res-1");

        mockMvc.perform(post(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isUnauthorized());
    }
}
