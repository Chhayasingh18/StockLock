package com.stocklock.flashsale.controller;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("PublicFlashSaleController Integration Tests")
class PublicFlashSaleControllerIntegrationTest {

    private static final String BASE_URL = "/api/v1/flash-sales/campaigns";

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

    private UserAccount seller;
    private UserAccount customer;
    private String sellerToken;
    private String customerToken;
    private Product product;

    private Instant pastStart;
    private Instant futureEnd;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        counterRepository.deleteAll();
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        seller = userAccountRepository.save(new UserAccount(
                "pub-seller@stocklock.io", passwordEncoder.encode("Password123!"), "Public Seller", UserRole.SELLER));
        sellerToken = jwtTokenProvider.generateToken(seller.getId(), seller.getEmail(), seller.getRole());

        customer = userAccountRepository.save(new UserAccount(
                "pub-customer@stocklock.io", passwordEncoder.encode("Password123!"), "Public Customer", UserRole.CUSTOMER));
        customerToken = jwtTokenProvider.generateToken(customer.getId(), customer.getEmail(), customer.getRole());

        product = productRepository.save(new Product(
                seller, "SKU-PUB-001", "Public Gadget", "Gadget description", "Tech", new BigDecimal("79.99"), null));

        inventoryService.initializeInventory(seller.getId(), product.getId(), new InitializeInventoryRequest(500));

        pastStart = Instant.now().minus(1, ChronoUnit.HOURS);
        futureEnd = Instant.now().plus(4, ChronoUnit.HOURS);
    }

    private FlashSaleCampaign createActiveCampaign(String name, String price, int qty, int pendingQty,
                                                   String idemKey, Instant startsAt, Instant endsAt) {
        FlashSaleCampaign campaign = campaignService.createCampaign(
                seller.getId(), product.getId(), name, "Campaign desc",
                new BigDecimal(price), qty, 2, idemKey, startsAt, endsAt);
        campaign = campaignService.activateCampaign(seller.getId(), campaign.getId());
        if (pendingQty > 0) {
            campaign.setPendingQuantity(pendingQty);
            campaign = campaignRepository.saveAndFlush(campaign);
        }
        return campaign;
    }

    // =========================================================================
    // ACCESS & PAGINATION
    // =========================================================================

    @Test
    @DisplayName("GET / — accessible unauthenticated, by CUSTOMER, and by SELLER with pagination")
    void listActiveCampaigns_accessAndPagination() throws Exception {
        createActiveCampaign("Sale Alpha", "19.99", 30, 5, "pub-a", pastStart, futureEnd);
        createActiveCampaign("Sale Beta", "0.00", 20, 20, "pub-b", pastStart, futureEnd);
        createActiveCampaign("Sale Gamma", "29.99", 15, 0, "pub-c", pastStart, futureEnd);

        // Unauthenticated
        mockMvc.perform(get(BASE_URL)
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "name,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].name", is("Sale Alpha")))
                .andExpect(jsonPath("$.content[0].availableQuantity", is(25)))
                .andExpect(jsonPath("$.content[1].name", is("Sale Beta")))
                .andExpect(jsonPath("$.content[1].campaignPrice", is(0.0)))
                .andExpect(jsonPath("$.content[1].availableQuantity", is(0)))
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(2)))
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.first", is(true)))
                .andExpect(jsonPath("$.last", is(false)));

        // Authenticated CUSTOMER
        mockMvc.perform(get(BASE_URL)
                        .param("page", "1")
                        .param("size", "2")
                        .param("sort", "name,asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name", is("Sale Gamma")))
                .andExpect(jsonPath("$.last", is(true)));

        // Authenticated SELLER
        mockMvc.perform(get(BASE_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(3)));
    }

    @Test
    @DisplayName("GET /{id} — accessible unauthenticated, by CUSTOMER, and by SELLER; hides internal fields")
    void getPublicCampaignDetail_accessAndFieldIsolation() throws Exception {
        FlashSaleCampaign active = createActiveCampaign(
                "Visible Detail", "14.50", 40, 12, "pub-detail-1", pastStart, futureEnd);

        // Unauthenticated
        mockMvc.perform(get(BASE_URL + "/" + active.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(active.getId().toString())))
                .andExpect(jsonPath("$.productId", is(product.getId().toString())))
                .andExpect(jsonPath("$.productName", is("Public Gadget")))
                .andExpect(jsonPath("$.productDescription", is("Gadget description")))
                .andExpect(jsonPath("$.name", is("Visible Detail")))
                .andExpect(jsonPath("$.campaignPrice", is(14.5)))
                .andExpect(jsonPath("$.availableQuantity", is(28)))
                .andExpect(jsonPath("$.perCustomerLimit", is(2)))
                .andExpect(jsonPath("$.sellerId").doesNotExist())
                .andExpect(jsonPath("$.sellerName").doesNotExist())
                .andExpect(jsonPath("$.requestedQuantity").doesNotExist())
                .andExpect(jsonPath("$.allocatedTotalQuantity").doesNotExist())
                .andExpect(jsonPath("$.allocatedRemainingQuantity").doesNotExist())
                .andExpect(jsonPath("$.pendingQuantity").doesNotExist())
                .andExpect(jsonPath("$.soldQuantity").doesNotExist())
                .andExpect(jsonPath("$.releasedQuantity").doesNotExist())
                .andExpect(jsonPath("$.status").doesNotExist())
                .andExpect(jsonPath("$.idempotencyKey").doesNotExist());

        // CUSTOMER & SELLER
        mockMvc.perform(get(BASE_URL + "/" + active.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get(BASE_URL + "/" + active.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerToken))
                .andExpect(status().isOk());
    }

    // =========================================================================
    // VISIBILITY EXCLUSIONS (LIST & DETAIL)
    // =========================================================================

    @Test
    @DisplayName("GET / and GET /{id} — exclude DRAFT, SCHEDULED, CANCELLED, ENDED, future, and expired campaigns")
    void visibilityExclusions_listAndDetail() throws Exception {
        FlashSaleCampaign visible = createActiveCampaign(
                "Only Visible", "10.00", 10, 0, "vis-only", pastStart, futureEnd);

        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(), "Draft", null,
                new BigDecimal("10.00"), 10, 1, "ex-draft", pastStart, futureEnd);

        FlashSaleCampaign scheduled = campaignService.createCampaign(
                seller.getId(), product.getId(), "Scheduled", null,
                new BigDecimal("10.00"), 10, 1, "ex-sched", pastStart, futureEnd);
        campaignService.scheduleCampaign(seller.getId(), scheduled.getId());

        FlashSaleCampaign cancelled = createActiveCampaign(
                "Cancelled", "10.00", 10, 0, "ex-cancel", pastStart, futureEnd);
        campaignService.cancelCampaign(seller.getId(), cancelled.getId());

        FlashSaleCampaign ended = createActiveCampaign(
                "Ended", "10.00", 10, 0, "ex-end", pastStart, futureEnd);
        campaignService.endCampaign(seller.getId(), ended.getId());

        FlashSaleCampaign future = createActiveCampaign(
                "Future", "10.00", 10, 0, "ex-future", Instant.now().plus(1, ChronoUnit.HOURS), futureEnd);

        FlashSaleCampaign expired = new FlashSaleCampaign(
                seller, product, "Expired", null,
                new BigDecimal("10.00"), 10, 1, "ex-expired",
                Instant.now().minus(3, ChronoUnit.HOURS), Instant.now().minus(1, ChronoUnit.MILLIS));
        expired.setStatus(CampaignStatus.ACTIVE);
        expired.setAllocatedTotalQuantity(10);
        expired.setAllocatedRemainingQuantity(10);
        expired = campaignRepository.saveAndFlush(expired);

        // Listing only includes the 1 visible campaign
        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].id", is(visible.getId().toString())));

        // Detail returns 404 for every non-visible campaign and missing UUID without leaking status/DB details
        for (UUID hiddenId : new UUID[]{
                UUID.randomUUID(),
                draft.getId(),
                scheduled.getId(),
                cancelled.getId(),
                ended.getId(),
                future.getId(),
                expired.getId()
        }) {
            mockMvc.perform(get(BASE_URL + "/" + hiddenId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status", is(404)))
                    .andExpect(jsonPath("$.error", is("Not Found")));
        }
    }
}
