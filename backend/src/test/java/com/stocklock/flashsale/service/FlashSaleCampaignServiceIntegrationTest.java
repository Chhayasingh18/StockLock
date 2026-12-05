package com.stocklock.flashsale.service;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.exception.CampaignNotFoundException;
import com.stocklock.flashsale.exception.DuplicateCampaignException;
import com.stocklock.flashsale.exception.InvalidCampaignStateException;
import com.stocklock.flashsale.exception.InvalidCampaignTimeWindowException;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.inventory.dto.InitializeInventoryRequest;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.exception.InsufficientInventoryException;
import com.stocklock.inventory.exception.InventoryNotFoundException;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.inventory.service.InventoryService;
import com.stocklock.product.entity.Product;
import com.stocklock.product.exception.ProductNotFoundException;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("FlashSaleCampaignService Integration Tests")
class FlashSaleCampaignServiceIntegrationTest {

    @Autowired
    private FlashSaleCampaignService campaignService;

    @Autowired
    private FlashSaleCampaignRepository campaignRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private UserAccount seller;
    private UserAccount otherSeller;
    private Product product;
    private Inventory inventory;

    private static final Instant STARTS_AT = Instant.now().plus(1, ChronoUnit.HOURS);
    private static final Instant ENDS_AT = Instant.now().plus(25, ChronoUnit.HOURS);

    @BeforeEach
    void setUp() {
        campaignRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        userAccountRepository.deleteAll();

        seller = userAccountRepository.save(new UserAccount(
                "seller@test.io",
                passwordEncoder.encode("Password1!"),
                "Test Seller",
                UserRole.SELLER
        ));

        otherSeller = userAccountRepository.save(new UserAccount(
                "other@test.io",
                passwordEncoder.encode("Password1!"),
                "Other Seller",
                UserRole.SELLER
        ));

        product = productRepository.save(new Product(
                seller,
                "SKU-FLASH-001",
                "Flash Widget",
                "A flash-sale widget",
                "Electronics",
                new BigDecimal("49.99"),
                null
        ));

        // Initialize inventory: 100 on-hand, 0 reserved
        inventoryService.initializeInventory(seller.getId(), product.getId(), new InitializeInventoryRequest(100));
        inventory = inventoryRepository.findByProductId(product.getId()).orElseThrow();
    }

    // =========================================================================
    // HAPPY PATH TESTS
    // =========================================================================

    @Test
    @DisplayName("createCampaign — creates a DRAFT campaign with correct fields")
    void createCampaign_success() {
        FlashSaleCampaign campaign = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Summer Flash", "Great deal",
                new BigDecimal("19.99"), 50, 2,
                "idem-key-001", STARTS_AT, ENDS_AT
        );

        assertThat(campaign.getId()).isNotNull();
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.DRAFT);
        assertThat(campaign.getName()).isEqualTo("Summer Flash");
        assertThat(campaign.getRequestedQuantity()).isEqualTo(50);
        assertThat(campaign.getPerCustomerLimit()).isEqualTo(2);
        assertThat(campaign.getAllocatedTotalQuantity()).isEqualTo(0);
        assertThat(campaign.getAllocatedRemainingQuantity()).isEqualTo(0);
        assertThat(campaign.getSoldQuantity()).isEqualTo(0);
        assertThat(campaign.getReleasedQuantity()).isEqualTo(0);
        assertThat(campaign.getPendingQuantity()).isEqualTo(0);
        assertThat(campaign.getSeller().getId()).isEqualTo(seller.getId());
        assertThat(campaign.getProduct().getId()).isEqualTo(product.getId());
    }

    @Test
    @DisplayName("scheduleCampaign — transitions DRAFT campaign to SCHEDULED")
    void scheduleCampaign_success() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Sched Flash", null,
                new BigDecimal("9.99"), 20, 1,
                "idem-key-002", STARTS_AT, ENDS_AT
        );

        FlashSaleCampaign scheduled = campaignService.scheduleCampaign(seller.getId(), draft.getId());

        assertThat(scheduled.getStatus()).isEqualTo(CampaignStatus.SCHEDULED);
    }

    @Test
    @DisplayName("activateCampaign — SCHEDULED→ACTIVE, inventory reserved_quantity increases by requestedQty")
    void activateCampaign_success() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Active Flash", null,
                new BigDecimal("9.99"), 40, 2,
                "idem-key-003", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());

        FlashSaleCampaign active = campaignService.activateCampaign(seller.getId(), draft.getId());

        // Campaign state
        assertThat(active.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
        assertThat(active.getAllocatedTotalQuantity()).isEqualTo(40);
        assertThat(active.getAllocatedRemainingQuantity()).isEqualTo(40);
        assertThat(active.getPendingQuantity()).isEqualTo(0);
        assertThat(active.getSoldQuantity()).isEqualTo(0);
        assertThat(active.getReleasedQuantity()).isEqualTo(0);

        // Accounting invariant: allocated_remaining + sold + released == allocated_total
        int invariantCheck = active.getAllocatedRemainingQuantity()
                + active.getSoldQuantity()
                + active.getReleasedQuantity();
        assertThat(invariantCheck).isEqualTo(active.getAllocatedTotalQuantity());

        // Inventory: reserved_quantity increased by requested (100 on-hand, was 0 reserved → now 40)
        Inventory inv = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(inv.getReservedQuantity()).isEqualTo(40);
        assertThat(inv.getOnHandQuantity()).isEqualTo(100);
    }

    @Test
    @DisplayName("endCampaign — ACTIVE→ENDED, reserved_quantity decreased, released_quantity updated")
    void endCampaign_success() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "End Flash", null,
                new BigDecimal("5.00"), 30, 1,
                "idem-key-004", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());
        campaignService.activateCampaign(seller.getId(), draft.getId());

        FlashSaleCampaign ended = campaignService.endCampaign(seller.getId(), draft.getId());

        assertThat(ended.getStatus()).isEqualTo(CampaignStatus.ENDED);
        // All 30 were unsold → released_quantity = 30, allocated_remaining = 0
        assertThat(ended.getReleasedQuantity()).isEqualTo(30);
        assertThat(ended.getAllocatedRemainingQuantity()).isEqualTo(0);

        // Accounting invariant holds
        int invariantCheck = ended.getAllocatedRemainingQuantity()
                + ended.getSoldQuantity()
                + ended.getReleasedQuantity();
        assertThat(invariantCheck).isEqualTo(ended.getAllocatedTotalQuantity());

        // Inventory reserved_quantity back to 0
        Inventory inv = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(inv.getReservedQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("cancelCampaign — ACTIVE→CANCELLED, inventory reservation released")
    void cancelCampaign_success() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Cancel Flash", null,
                new BigDecimal("7.00"), 25, 1,
                "idem-key-005", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());
        campaignService.activateCampaign(seller.getId(), draft.getId());

        FlashSaleCampaign cancelled = campaignService.cancelCampaign(seller.getId(), draft.getId());

        assertThat(cancelled.getStatus()).isEqualTo(CampaignStatus.CANCELLED);
        assertThat(cancelled.getReleasedQuantity()).isEqualTo(25);
        assertThat(cancelled.getAllocatedRemainingQuantity()).isEqualTo(0);

        // Accounting invariant holds
        int invariantCheck = cancelled.getAllocatedRemainingQuantity()
                + cancelled.getSoldQuantity()
                + cancelled.getReleasedQuantity();
        assertThat(invariantCheck).isEqualTo(cancelled.getAllocatedTotalQuantity());

        // Inventory reserved_quantity back to 0
        Inventory inv = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(inv.getReservedQuantity()).isEqualTo(0);
    }

    // =========================================================================
    // FAILURE CASES
    // =========================================================================

    @Test
    @DisplayName("activateCampaign — CampaignNotFoundException when campaign ID does not exist")
    void activateCampaign_campaignNotFound() {
        assertThrows(CampaignNotFoundException.class,
                () -> campaignService.activateCampaign(UUID.randomUUID()));
    }

    @Test
    @DisplayName("activateCampaign — InsufficientInventoryException when requested > available")
    void activateCampaign_insufficientInventory() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Oversize Flash", null,
                new BigDecimal("9.99"), 200, 1,
                "idem-key-006", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());

        assertThrows(InsufficientInventoryException.class,
                () -> campaignService.activateCampaign(seller.getId(), draft.getId()));
    }

    @Test
    @DisplayName("activateCampaign — InvalidCampaignStateException when campaign is already ENDED")
    void activateCampaign_wrongStatus() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "End Before Flash", null,
                new BigDecimal("9.99"), 10, 1,
                "idem-key-007", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());
        campaignService.activateCampaign(seller.getId(), draft.getId());
        campaignService.endCampaign(seller.getId(), draft.getId());

        assertThrows(InvalidCampaignStateException.class,
                () -> campaignService.activateCampaign(seller.getId(), draft.getId()));
    }

    @Test
    @DisplayName("activateCampaign — InventoryNotFoundException when inventory missing")
    void activateCampaign_inventoryNotFound() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "No Inv Flash", null,
                new BigDecimal("5.00"), 10, 1,
                "idem-key-008", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());

        inventoryRepository.deleteAll();

        assertThrows(InventoryNotFoundException.class,
                () -> campaignService.activateCampaign(seller.getId(), draft.getId()));
    }

    @Test
    @DisplayName("createCampaign — InventoryNotFoundException when inventory not initialized")
    void createCampaign_inventoryNotFound() {
        Product productNoInv = productRepository.save(new Product(
                seller,
                "SKU-NOINV-001",
                "No-Inv Widget",
                "No inventory",
                "Misc",
                new BigDecimal("5.00"),
                null
        ));

        assertThrows(InventoryNotFoundException.class,
                () -> campaignService.createCampaign(
                        seller.getId(), productNoInv.getId(),
                        "No Inv Create Flash", null,
                        new BigDecimal("5.00"), 10, 1,
                        "idem-key-008-b", STARTS_AT, ENDS_AT
                ));
    }

    @Test
    @DisplayName("createCampaign — DuplicateCampaignException on duplicate idempotency key for same seller")
    void createCampaign_duplicateIdempotencyKey() {
        campaignService.createCampaign(
                seller.getId(), product.getId(),
                "First", null,
                new BigDecimal("9.99"), 10, 1,
                "idem-key-dupe", STARTS_AT, ENDS_AT
        );

        assertThrows(DuplicateCampaignException.class,
                () -> campaignService.createCampaign(
                        seller.getId(), product.getId(),
                        "Second", null,
                        new BigDecimal("9.99"), 10, 1,
                        "idem-key-dupe", STARTS_AT, ENDS_AT
                )
        );
    }

    @Test
    @DisplayName("createCampaign — AccessDeniedException when seller does not own the product")
    void createCampaign_ownershipMismatch() {
        assertThrows(AccessDeniedException.class,
                () -> campaignService.createCampaign(
                        otherSeller.getId(), product.getId(),
                        "Hijack Flash", null,
                        new BigDecimal("9.99"), 10, 1,
                        "idem-key-009", STARTS_AT, ENDS_AT
                )
        );
    }

    @Test
    @DisplayName("createCampaign — ProductNotFoundException when product does not exist")
    void createCampaign_productNotFound() {
        assertThrows(ProductNotFoundException.class,
                () -> campaignService.createCampaign(
                        seller.getId(), UUID.randomUUID(),
                        "Ghost Flash", null,
                        new BigDecimal("9.99"), 10, 1,
                        "idem-key-010", STARTS_AT, ENDS_AT
                )
        );
    }

    @Test
    @DisplayName("scheduleCampaign — InvalidCampaignStateException when campaign is already ACTIVE")
    void scheduleCampaign_notDraft() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Sched Active Flash", null,
                new BigDecimal("9.99"), 10, 1,
                "idem-key-011", STARTS_AT, ENDS_AT
        );
        campaignService.scheduleCampaign(seller.getId(), draft.getId());
        campaignService.activateCampaign(seller.getId(), draft.getId());

        assertThrows(InvalidCampaignStateException.class,
                () -> campaignService.scheduleCampaign(seller.getId(), draft.getId()));
    }

    @Test
    @DisplayName("createCampaign — InvalidCampaignTimeWindowException when endsAt is before startsAt")
    void createCampaign_invalidTimeWindow() {
        Instant badStart = Instant.now().plus(10, ChronoUnit.HOURS);
        Instant badEnd = Instant.now().plus(1, ChronoUnit.HOURS); // ends before starts

        assertThrows(InvalidCampaignTimeWindowException.class,
                () -> campaignService.createCampaign(
                        seller.getId(), product.getId(),
                        "Bad Window Flash", null,
                        new BigDecimal("9.99"), 10, 1,
                        "idem-key-012", badStart, badEnd
                )
        );
    }

    @Test
    @DisplayName("getCampaign — returns correct campaign by ID")
    void getCampaign_success() {
        FlashSaleCampaign created = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Retrieve Flash", null,
                new BigDecimal("9.99"), 10, 1,
                "idem-key-013", STARTS_AT, ENDS_AT
        );

        FlashSaleCampaign fetched = campaignService.getCampaign(created.getId());
        assertThat(fetched.getId()).isEqualTo(created.getId());
        assertThat(fetched.getName()).isEqualTo("Retrieve Flash");
    }

    @Test
    @DisplayName("getSellerCampaigns — returns only campaigns belonging to this seller")
    void getSellerCampaigns_success() {
        campaignService.createCampaign(
                seller.getId(), product.getId(), "My Campaign", null,
                new BigDecimal("9.99"), 10, 1, "idem-key-014", STARTS_AT, ENDS_AT
        );

        assertThat(campaignService.getSellerCampaigns(seller.getId())).hasSize(1);
        assertThat(campaignService.getSellerCampaigns(otherSeller.getId())).isEmpty();
    }

    @Test
    @DisplayName("cancelCampaign — DRAFT campaign can be cancelled without touching inventory")
    void cancelDraftCampaign_noInventoryChange() {
        FlashSaleCampaign draft = campaignService.createCampaign(
                seller.getId(), product.getId(),
                "Cancel Draft Flash", null,
                new BigDecimal("9.99"), 10, 1,
                "idem-key-015", STARTS_AT, ENDS_AT
        );

        FlashSaleCampaign cancelled = campaignService.cancelCampaign(seller.getId(), draft.getId());
        assertThat(cancelled.getStatus()).isEqualTo(CampaignStatus.CANCELLED);

        // Inventory reserved_quantity should remain 0 (no allocation was made)
        Inventory inv = inventoryRepository.findByProductId(product.getId()).orElseThrow();
        assertThat(inv.getReservedQuantity()).isEqualTo(0);
    }
}
