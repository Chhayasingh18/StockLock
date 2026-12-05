package com.stocklock.flashsale.repository;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounter;
import com.stocklock.flashsale.entity.FlashSaleCustomerCounterId;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Flash Sale Repository Integration Tests")
class FlashSaleRepositoryTest {

    @Autowired
    private FlashSaleCampaignRepository campaignRepository;

    @Autowired
    private FlashSaleCustomerCounterRepository customerCounterRepository;

    @Autowired
    private FlashSaleReservationRepository reservationRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private ProductRepository productRepository;

    private UserAccount seller;
    private UserAccount customer;
    private Product product;

    @BeforeEach
    void setUp() {
        seller = userAccountRepository.save(new UserAccount(
                "seller-" + System.nanoTime() + "@stocklock.test",
                "hashedpassword",
                "Test Seller",
                UserRole.SELLER
        ));

        customer = userAccountRepository.save(new UserAccount(
                "customer-" + System.nanoTime() + "@stocklock.test",
                "hashedpassword",
                "Test Customer",
                UserRole.CUSTOMER
        ));

        product = productRepository.save(new Product(
                seller,
                "SKU-" + System.nanoTime(),
                "Flash Sale Gadget",
                "High performance gadget",
                "ELECTRONICS",
                new BigDecimal("99.99"),
                "https://example.com/gadget.png"
        ));
    }

    @Test
    @DisplayName("Should persist FlashSaleCampaign with exact precision, enums, and timestamps")
    void shouldPersistFlashSaleCampaign() {
        Instant startsAt = Instant.now().plus(1, ChronoUnit.HOURS);
        Instant endsAt = Instant.now().plus(2, ChronoUnit.HOURS);
        BigDecimal price = new BigDecimal("49.99");

        FlashSaleCampaign campaign = new FlashSaleCampaign(
                seller,
                product,
                "Summer Midnight Flash",
                "Special limited midnight flash sale",
                price,
                100,
                2,
                "idem-camp-01",
                startsAt,
                endsAt
        );

        FlashSaleCampaign saved = campaignRepository.saveAndFlush(campaign);

        assertNotNull(saved.getId(), "Generated UUID primary key must be present");
        assertEquals(seller.getId(), saved.getSeller().getId());
        assertEquals(product.getId(), saved.getProduct().getId());
        assertEquals("Summer Midnight Flash", saved.getName());
        assertEquals(0, price.compareTo(saved.getCampaignPrice()), "Price precision must be preserved");
        assertEquals(100, saved.getRequestedQuantity());
        assertEquals(0, saved.getAllocatedTotalQuantity());
        assertEquals(0, saved.getAllocatedRemainingQuantity());
        assertEquals(0, saved.getPendingQuantity());
        assertEquals(0, saved.getSoldQuantity());
        assertEquals(0, saved.getReleasedQuantity());
        assertEquals(2, saved.getPerCustomerLimit());
        assertEquals(CampaignStatus.DRAFT, saved.getStatus());
        assertEquals("idem-camp-01", saved.getIdempotencyKey());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
    }

    @Test
    @DisplayName("Should query campaigns by seller, product, status, and active time window")
    void shouldQueryCampaigns() {
        Instant now = Instant.now();
        Instant past = now.minus(2, ChronoUnit.HOURS);
        Instant future = now.plus(2, ChronoUnit.HOURS);

        FlashSaleCampaign activeCampaign = new FlashSaleCampaign(
                seller, product, "Active Campaign", "desc", new BigDecimal("25.00"), 50, 1, "idem-act-1", past, future
        );
        activeCampaign.setStatus(CampaignStatus.ACTIVE);
        activeCampaign.setAllocatedTotalQuantity(50);
        activeCampaign.setAllocatedRemainingQuantity(50);
        campaignRepository.saveAndFlush(activeCampaign);

        FlashSaleCampaign scheduledCampaign = new FlashSaleCampaign(
                seller, product, "Scheduled Campaign", "desc", new BigDecimal("35.00"), 50, 1, "idem-sch-1", future, future.plus(2, ChronoUnit.HOURS)
        );
        scheduledCampaign.setStatus(CampaignStatus.SCHEDULED);
        campaignRepository.saveAndFlush(scheduledCampaign);

        List<FlashSaleCampaign> sellerCampaigns = campaignRepository.findBySellerId(seller.getId());
        assertEquals(2, sellerCampaigns.size());

        List<FlashSaleCampaign> productCampaigns = campaignRepository.findByProductId(product.getId());
        assertEquals(2, productCampaigns.size());

        List<FlashSaleCampaign> activeList = campaignRepository.findByStatus(CampaignStatus.ACTIVE);
        assertFalse(activeList.isEmpty());

        List<FlashSaleCampaign> windowList = campaignRepository.findActiveCampaignsWithinWindow(CampaignStatus.ACTIVE, now);
        assertEquals(1, windowList.size());
        assertEquals(activeCampaign.getId(), windowList.get(0).getId());

        assertTrue(campaignRepository.existsBySellerIdAndIdempotencyKey(seller.getId(), "idem-act-1"));
        assertFalse(campaignRepository.existsBySellerIdAndIdempotencyKey(seller.getId(), "non-existent-key"));
    }

    @Test
    @DisplayName("Should persist and query FlashSaleCustomerCounter with composite primary key")
    void shouldPersistAndQueryCustomerCounter() {
        FlashSaleCampaign campaign = campaignRepository.saveAndFlush(new FlashSaleCampaign(
                seller, product, "Counter Campaign", "desc", new BigDecimal("19.99"), 50, 2, "idem-cc-1",
                Instant.now().plus(1, ChronoUnit.HOURS), Instant.now().plus(2, ChronoUnit.HOURS)
        ));

        FlashSaleCustomerCounter counter = new FlashSaleCustomerCounter(campaign, customer, 2);
        FlashSaleCustomerCounter savedCounter = customerCounterRepository.saveAndFlush(counter);

        assertNotNull(savedCounter.getId());
        assertEquals(campaign.getId(), savedCounter.getId().getCampaignId());
        assertEquals(customer.getId(), savedCounter.getId().getCustomerId());
        assertEquals(2, savedCounter.getReservedQuantity());
        assertNotNull(savedCounter.getUpdatedAt());

        Optional<FlashSaleCustomerCounter> loaded = customerCounterRepository.findByIdCampaignIdAndIdCustomerId(
                campaign.getId(), customer.getId()
        );
        assertTrue(loaded.isPresent());
        assertEquals(2, loaded.get().getReservedQuantity());

        List<FlashSaleCustomerCounter> byCustomer = customerCounterRepository.findByIdCustomerId(customer.getId());
        assertEquals(1, byCustomer.size());

        assertTrue(customerCounterRepository.existsByIdCampaignIdAndIdCustomerId(campaign.getId(), customer.getId()));
    }

    @Test
    @DisplayName("Should persist and query FlashSaleReservation with customer idempotency and expiry")
    void shouldPersistAndQueryReservation() {
        FlashSaleCampaign campaign = campaignRepository.saveAndFlush(new FlashSaleCampaign(
                seller, product, "Res Campaign", "desc", new BigDecimal("19.99"), 50, 2, "idem-res-camp",
                Instant.now().plus(1, ChronoUnit.HOURS), Instant.now().plus(2, ChronoUnit.HOURS)
        ));

        Instant expiresAt = Instant.now().plus(15, ChronoUnit.MINUTES);
        FlashSaleReservation reservation = new FlashSaleReservation(
                campaign, customer, 2, "idem-res-key-01", expiresAt
        );

        FlashSaleReservation savedRes = reservationRepository.saveAndFlush(reservation);

        assertNotNull(savedRes.getId());
        assertEquals(campaign.getId(), savedRes.getCampaign().getId());
        assertEquals(customer.getId(), savedRes.getCustomer().getId());
        assertEquals(2, savedRes.getQuantity());
        assertEquals(ReservationStatus.PENDING, savedRes.getStatus());
        assertEquals("idem-res-key-01", savedRes.getIdempotencyKey());
        assertNotNull(savedRes.getCreatedAt());
        assertNotNull(savedRes.getUpdatedAt());

        Optional<FlashSaleReservation> byKey = reservationRepository.findByCustomerIdAndIdempotencyKey(
                customer.getId(), "idem-res-key-01"
        );
        assertTrue(byKey.isPresent());
        assertEquals(savedRes.getId(), byKey.get().getId());

        assertTrue(reservationRepository.existsByCustomerIdAndIdempotencyKey(customer.getId(), "idem-res-key-01"));
        assertFalse(reservationRepository.existsByCustomerIdAndIdempotencyKey(customer.getId(), "other-key"));

        // Test expired query
        List<FlashSaleReservation> expired = reservationRepository.findExpiredReservations(
                ReservationStatus.PENDING, Instant.now().plus(20, ChronoUnit.MINUTES)
        );
        assertEquals(1, expired.size());
        assertEquals(savedRes.getId(), expired.get(0).getId());

        List<FlashSaleReservation> notYetExpired = reservationRepository.findExpiredReservations(
                ReservationStatus.PENDING, Instant.now().minus(5, ChronoUnit.MINUTES)
        );
        assertTrue(notYetExpired.isEmpty());
    }
}
