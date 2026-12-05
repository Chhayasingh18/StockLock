package com.stocklock.flashsale.service;

import com.stocklock.flashsale.dto.PublicCampaignResponse;
import com.stocklock.flashsale.dto.ReservationResponse;
import com.stocklock.flashsale.dto.SellerCampaignResponse;
import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.flashsale.repository.FlashSaleCustomerCounterRepository;
import com.stocklock.flashsale.repository.FlashSaleReservationRepository;
import com.stocklock.inventory.dto.InitializeInventoryRequest;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.inventory.service.InventoryService;
import com.stocklock.product.dto.PagedResponse;
import com.stocklock.product.entity.Product;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("FlashSale Pagination Service & Repository Tests")
class FlashSalePaginationIntegrationTest {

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

    private UserAccount seller1;
    private UserAccount seller2;
    private UserAccount customer1;
    private UserAccount customer2;
    private Product product1;
    private Product product2;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        counterRepository.deleteAll();
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        seller1 = userAccountRepository.save(new UserAccount(
                "seller1-page@test.io", passwordEncoder.encode("Password1!"), "Seller One", UserRole.SELLER));
        seller2 = userAccountRepository.save(new UserAccount(
                "seller2-page@test.io", passwordEncoder.encode("Password1!"), "Seller Two", UserRole.SELLER));
        customer1 = userAccountRepository.save(new UserAccount(
                "cust1-page@test.io", passwordEncoder.encode("Password1!"), "Customer One", UserRole.CUSTOMER));
        customer2 = userAccountRepository.save(new UserAccount(
                "cust2-page@test.io", passwordEncoder.encode("Password1!"), "Customer Two", UserRole.CUSTOMER));

        product1 = productRepository.save(new Product(
                seller1, "SKU-PAGE-1", "Widget Alpha", "Alpha desc", "Tech", new BigDecimal("50.00"), null));
        product2 = productRepository.save(new Product(
                seller2, "SKU-PAGE-2", "Widget Beta", "Beta desc", "Tech", new BigDecimal("60.00"), null));

        inventoryService.initializeInventory(seller1.getId(), product1.getId(), new InitializeInventoryRequest(500));
        inventoryService.initializeInventory(seller2.getId(), product2.getId(), new InitializeInventoryRequest(500));
    }

    @Test
    @DisplayName("getSellerCampaigns(sellerId, pageable) — paginates, sorts, maps DTOs, and isolates by seller")
    void sellerCampaignPagination_andIsolation() {
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant end = Instant.now().plus(5, ChronoUnit.HOURS);

        FlashSaleCampaign c1 = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Alpha Sale", "Desc A",
                new BigDecimal("10.00"), 20, 2, "s1-c1", start, end);
        FlashSaleCampaign c2 = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Beta Sale", "Desc B",
                new BigDecimal("20.00"), 30, 3, "s1-c2", start, end);
        FlashSaleCampaign c3 = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Gamma Sale", "Desc C",
                new BigDecimal("30.00"), 40, 4, "s1-c3", start, end);
        campaignService.activateCampaign(seller1.getId(), c2.getId());

        // Seller 2 campaign must never appear in Seller 1's page
        campaignService.createCampaign(
                seller2.getId(), product2.getId(), "Seller2 Sale", "Other",
                new BigDecimal("15.00"), 10, 1, "s2-c1", start, end);

        PagedResponse<SellerCampaignResponse> page0 = campaignService.getSellerCampaigns(
                seller1.getId(), PageRequest.of(0, 2, Sort.by("name").ascending()));
        PagedResponse<SellerCampaignResponse> page1 = campaignService.getSellerCampaigns(
                seller1.getId(), PageRequest.of(1, 2, Sort.by("name").ascending()));

        assertThat(page0.totalElements()).isEqualTo(3);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.page()).isEqualTo(0);
        assertThat(page0.size()).isEqualTo(2);
        assertThat(page0.first()).isTrue();
        assertThat(page0.last()).isFalse();
        assertThat(page0.content())
                .extracting(SellerCampaignResponse::name)
                .containsExactly("Alpha Sale", "Beta Sale");
        assertThat(page0.content().get(0).id()).isEqualTo(c1.getId());
        assertThat(page0.content().get(1).allocatedTotalQuantity()).isEqualTo(30);
        assertThat(page0.content().get(1).status()).isEqualTo(CampaignStatus.ACTIVE);

        assertThat(page1.first()).isFalse();
        assertThat(page1.last()).isTrue();
        assertThat(page1.content())
                .extracting(SellerCampaignResponse::id)
                .containsExactly(c3.getId());
        assertThat(page1.content())
                .allMatch(r -> r.sellerId().equals(seller1.getId()));
    }

    @Test
    @DisplayName("getActiveCampaigns(pageable) — includes only ACTIVE within window and excludes all other statuses/windows")
    void publicCampaignPagination_excludesNonActiveAndOutOfWindow() {
        Instant now = Instant.now();
        Instant pastStart = now.minus(1, ChronoUnit.HOURS);
        Instant futureEnd = now.plus(4, ChronoUnit.HOURS);

        // 3 visible ACTIVE campaigns
        FlashSaleCampaign visible1 = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Visible A", "Desc 1",
                new BigDecimal("11.00"), 25, 2, "vis-1", pastStart, futureEnd);
        campaignService.activateCampaign(seller1.getId(), visible1.getId());

        FlashSaleCampaign visible2 = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Visible B", "Desc 2",
                new BigDecimal("0.00"), 15, 1, "vis-2", pastStart, futureEnd);
        campaignService.activateCampaign(seller1.getId(), visible2.getId());

        FlashSaleCampaign visible3 = campaignService.createCampaign(
                seller2.getId(), product2.getId(), "Visible C", "Desc 3",
                new BigDecimal("22.00"), 35, 3, "vis-3", pastStart, futureEnd);
        campaignService.activateCampaign(seller2.getId(), visible3.getId());

        // Excluded: DRAFT, SCHEDULED, CANCELLED, ENDED
        campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Draft Sale", null,
                new BigDecimal("10.00"), 10, 1, "ex-draft", pastStart, futureEnd);

        FlashSaleCampaign scheduled = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Scheduled Sale", null,
                new BigDecimal("10.00"), 10, 1, "ex-sched", pastStart, futureEnd);
        campaignService.scheduleCampaign(seller1.getId(), scheduled.getId());

        FlashSaleCampaign cancelled = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Cancelled Sale", null,
                new BigDecimal("10.00"), 10, 1, "ex-cancel", pastStart, futureEnd);
        campaignService.activateCampaign(seller1.getId(), cancelled.getId());
        campaignService.cancelCampaign(seller1.getId(), cancelled.getId());

        FlashSaleCampaign ended = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Ended Sale", null,
                new BigDecimal("10.00"), 10, 1, "ex-end", pastStart, futureEnd);
        campaignService.activateCampaign(seller1.getId(), ended.getId());
        campaignService.endCampaign(seller1.getId(), ended.getId());

        // Excluded: ACTIVE but startsAt in future
        FlashSaleCampaign futureStart = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Future Start", null,
                new BigDecimal("10.00"), 10, 1, "ex-future", now.plus(1, ChronoUnit.HOURS), futureEnd);
        campaignService.activateCampaign(seller1.getId(), futureStart.getId());

        // Excluded: ACTIVE but endsAt in past (persisted directly to test expired window)
        FlashSaleCampaign expiredWindow = new FlashSaleCampaign(
                seller1, product1, "Expired Window", null,
                new BigDecimal("10.00"), 10, 1, "ex-past-end",
                now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.SECONDS));
        expiredWindow.setStatus(CampaignStatus.ACTIVE);
        expiredWindow.setAllocatedTotalQuantity(10);
        expiredWindow.setAllocatedRemainingQuantity(10);
        campaignRepository.saveAndFlush(expiredWindow);

        PagedResponse<PublicCampaignResponse> page0 = campaignService.getActiveCampaigns(
                PageRequest.of(0, 2, Sort.by("name").ascending()));
        PagedResponse<PublicCampaignResponse> page1 = campaignService.getActiveCampaigns(
                PageRequest.of(1, 2, Sort.by("name").ascending()));

        assertThat(page0.totalElements()).isEqualTo(3);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.first()).isTrue();
        assertThat(page0.last()).isFalse();
        assertThat(page0.content())
                .extracting(PublicCampaignResponse::name)
                .containsExactly("Visible A", "Visible B");
        assertThat(page0.content().get(0).availableQuantity()).isEqualTo(25);
        assertThat(page0.content().get(1).campaignPrice()).isEqualByComparingTo("0.00");

        assertThat(page1.first()).isFalse();
        assertThat(page1.last()).isTrue();
        assertThat(page1.content())
                .extracting(PublicCampaignResponse::id)
                .containsExactly(visible3.getId());
    }

    @Test
    @DisplayName("findActiveCampaignsWithinWindow(status, now, pageable) — excludes when endsAt == now")
    void repositoryPublicPagination_excludesBoundaryEndsAtEqualToNow() {
        Instant boundaryNow = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        FlashSaleCampaign endsAtNow = new FlashSaleCampaign(
                seller1, product1, "Boundary End", null,
                new BigDecimal("10.00"), 10, 1, "boundary-end",
                boundaryNow.minus(1, ChronoUnit.HOURS), boundaryNow);
        endsAtNow.setStatus(CampaignStatus.ACTIVE);
        endsAtNow.setAllocatedTotalQuantity(10);
        endsAtNow.setAllocatedRemainingQuantity(10);
        campaignRepository.saveAndFlush(endsAtNow);

        FlashSaleCampaign startsAtNow = new FlashSaleCampaign(
                seller1, product1, "Boundary Start", null,
                new BigDecimal("10.00"), 10, 1, "boundary-start",
                boundaryNow, boundaryNow.plus(1, ChronoUnit.HOURS));
        startsAtNow.setStatus(CampaignStatus.ACTIVE);
        startsAtNow.setAllocatedTotalQuantity(10);
        startsAtNow.setAllocatedRemainingQuantity(10);
        campaignRepository.saveAndFlush(startsAtNow);

        Page<FlashSaleCampaign> result = campaignRepository.findActiveCampaignsWithinWindow(
                CampaignStatus.ACTIVE, boundaryNow, PageRequest.of(0, 10));

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent())
                .extracting(FlashSaleCampaign::getId)
                .containsExactly(startsAtNow.getId());
    }

    @Test
    @DisplayName("getCustomerReservations(customerId, pageable) — paginates, sorts, maps DTOs, and isolates by customer")
    void customerReservationPagination_andIsolation() {
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant end = Instant.now().plus(5, ChronoUnit.HOURS);

        FlashSaleCampaign campaign = campaignService.createCampaign(
                seller1.getId(), product1.getId(), "Res Page Sale", "Desc",
                new BigDecimal("15.00"), 100, 10, "res-page-camp", start, end);
        campaignService.activateCampaign(seller1.getId(), campaign.getId());

        FlashSaleReservation r1 = reservationService.createReservation(customer1.getId(), campaign.getId(), 1, "c1-r1");
        FlashSaleReservation r2 = reservationService.createReservation(customer1.getId(), campaign.getId(), 2, "c1-r2");
        FlashSaleReservation r3 = reservationService.createReservation(customer1.getId(), campaign.getId(), 3, "c1-r3");
        reservationService.confirmReservation(customer1.getId(), r2.getId());

        // Customer 2 reservation must never appear in Customer 1's page
        reservationService.createReservation(customer2.getId(), campaign.getId(), 2, "c2-r1");

        PagedResponse<ReservationResponse> page0 = reservationService.getCustomerReservations(
                customer1.getId(), PageRequest.of(0, 2, Sort.by("quantity").ascending()));
        PagedResponse<ReservationResponse> page1 = reservationService.getCustomerReservations(
                customer1.getId(), PageRequest.of(1, 2, Sort.by("quantity").ascending()));

        assertThat(page0.totalElements()).isEqualTo(3);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.first()).isTrue();
        assertThat(page0.last()).isFalse();
        assertThat(page0.content())
                .extracting(ReservationResponse::id)
                .containsExactly(r1.getId(), r2.getId());
        assertThat(page0.content().get(0).campaignName()).isEqualTo("Res Page Sale");
        assertThat(page0.content().get(1).status()).isEqualTo(ReservationStatus.CONFIRMED);

        assertThat(page1.first()).isFalse();
        assertThat(page1.last()).isTrue();
        assertThat(page1.content())
                .extracting(ReservationResponse::id)
                .containsExactly(r3.getId());
        assertThat(page1.content())
                .allMatch(r -> r.customerId().equals(customer1.getId()));
    }
}
