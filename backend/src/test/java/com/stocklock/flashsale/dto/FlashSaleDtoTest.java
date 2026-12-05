package com.stocklock.flashsale.dto;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.entity.FlashSaleReservation;
import com.stocklock.flashsale.entity.ReservationStatus;
import com.stocklock.product.entity.Product;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("FlashSale DTO Validation & Mapping Tests")
class FlashSaleDtoTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    private static final Instant STARTS_AT = Instant.now().plus(1, ChronoUnit.HOURS);
    private static final Instant ENDS_AT = Instant.now().plus(2, ChronoUnit.HOURS);

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    private CreateCampaignRequest validCampaignRequest(BigDecimal price) {
        return new CreateCampaignRequest(
                UUID.randomUUID(),
                "Summer Flash Sale",
                "Limited time offer",
                price,
                100,
                2,
                "camp-idem-001",
                STARTS_AT,
                ENDS_AT
        );
    }

    // =========================================================================
    // CreateCampaignRequest Validation
    // =========================================================================

    @Test
    @DisplayName("CreateCampaignRequest — valid request with positive price passes")
    void createCampaignRequest_validPositivePrice() {
        Set<ConstraintViolation<CreateCampaignRequest>> violations =
                validator.validate(validCampaignRequest(new BigDecimal("19.99")));

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("CreateCampaignRequest — zero-price campaign (0.00 and 0) is valid")
    void createCampaignRequest_zeroPriceValid() {
        assertThat(validator.validate(validCampaignRequest(new BigDecimal("0.00")))).isEmpty();
        assertThat(validator.validate(validCampaignRequest(BigDecimal.ZERO))).isEmpty();
    }

    @Test
    @DisplayName("CreateCampaignRequest — negative campaign price fails validation")
    void createCampaignRequest_negativePriceFails() {
        Set<ConstraintViolation<CreateCampaignRequest>> violations =
                validator.validate(validCampaignRequest(new BigDecimal("-0.01")));

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("campaignPrice");
    }

    @Test
    @DisplayName("CreateCampaignRequest — excessive decimal or integer precision fails validation")
    void createCampaignRequest_excessivePrecisionFails() {
        Set<ConstraintViolation<CreateCampaignRequest>> decimalViolations =
                validator.validate(validCampaignRequest(new BigDecimal("12.345")));
        assertThat(decimalViolations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("campaignPrice");

        Set<ConstraintViolation<CreateCampaignRequest>> integerViolations =
                validator.validate(validCampaignRequest(new BigDecimal("12345678901.00")));
        assertThat(integerViolations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("campaignPrice");
    }

    @Test
    @DisplayName("CreateCampaignRequest — invalid quantities fail validation")
    void createCampaignRequest_invalidQuantitiesFail() {
        CreateCampaignRequest zeroQty = new CreateCampaignRequest(
                UUID.randomUUID(), "Sale", null, new BigDecimal("10.00"),
                0, 0, "idem-001", STARTS_AT, ENDS_AT
        );

        Set<ConstraintViolation<CreateCampaignRequest>> violations = validator.validate(zeroQty);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactlyInAnyOrder("requestedQuantity", "perCustomerLimit");
    }

    @Test
    @DisplayName("CreateCampaignRequest — missing required fields fail validation")
    void createCampaignRequest_missingRequiredFieldsFail() {
        CreateCampaignRequest missing = new CreateCampaignRequest(
                null, "  ", null, null, null, null, "", null, null
        );

        Set<ConstraintViolation<CreateCampaignRequest>> violations = validator.validate(missing);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactlyInAnyOrder(
                        "productId",
                        "name",
                        "campaignPrice",
                        "requestedQuantity",
                        "perCustomerLimit",
                        "idempotencyKey",
                        "startsAt",
                        "endsAt"
                );
    }

    @Test
    @DisplayName("CreateCampaignRequest — idempotencyKey exceeding 64 chars fails validation")
    void createCampaignRequest_idempotencyKeyTooLongFails() {
        String key65 = "a".repeat(65);
        CreateCampaignRequest req = new CreateCampaignRequest(
                UUID.randomUUID(), "Sale", null, new BigDecimal("5.00"),
                10, 1, key65, STARTS_AT, ENDS_AT
        );

        Set<ConstraintViolation<CreateCampaignRequest>> violations = validator.validate(req);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("idempotencyKey");
    }

    // =========================================================================
    // CreateReservationRequest Validation
    // =========================================================================

    @Test
    @DisplayName("CreateReservationRequest — valid request and 64-char idempotencyKey pass")
    void createReservationRequest_valid() {
        CreateReservationRequest req = new CreateReservationRequest(UUID.randomUUID(), 3, "k".repeat(64));
        assertThat(validator.validate(req)).isEmpty();
    }

    @Test
    @DisplayName("CreateReservationRequest — invalid quantity and missing fields fail validation")
    void createReservationRequest_invalidFieldsFail() {
        Set<ConstraintViolation<CreateReservationRequest>> zeroQty =
                validator.validate(new CreateReservationRequest(UUID.randomUUID(), 0, "idem-1"));
        assertThat(zeroQty)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("quantity");

        Set<ConstraintViolation<CreateReservationRequest>> missing =
                validator.validate(new CreateReservationRequest(null, null, " "));
        assertThat(missing)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactlyInAnyOrder("campaignId", "quantity", "idempotencyKey");
    }

    @Test
    @DisplayName("CreateReservationRequest — idempotencyKey exceeding 64 chars fails validation")
    void createReservationRequest_idempotencyKeyTooLongFails() {
        Set<ConstraintViolation<CreateReservationRequest>> violations =
                validator.validate(new CreateReservationRequest(UUID.randomUUID(), 1, "x".repeat(65)));

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("idempotencyKey");
    }

    // =========================================================================
    // Response Mapping & Field Exposure
    // =========================================================================

    @Test
    @DisplayName("SellerCampaignResponse — maps all seller fields and omits idempotencyKey")
    void sellerCampaignResponse_mapsFieldsAndOmitsIdempotencyKey() {
        UserAccount seller = new UserAccount("seller@test.io", "hash", "Seller Name", UserRole.SELLER);
        UUID sellerId = UUID.randomUUID();
        seller.setId(sellerId);

        Product product = new Product(seller, "SKU-001", "Widget", "Prod Desc", "Tech", new BigDecimal("50.00"), null);
        UUID productId = UUID.randomUUID();
        product.setId(productId);

        FlashSaleCampaign campaign = new FlashSaleCampaign(
                seller, product, "Flash Widget", "Campaign Desc",
                new BigDecimal("25.00"), 100, 3, "secret-idem-key", STARTS_AT, ENDS_AT
        );
        UUID campaignId = UUID.randomUUID();
        campaign.setId(campaignId);
        campaign.setStatus(CampaignStatus.ACTIVE);
        campaign.setAllocatedTotalQuantity(100);
        campaign.setAllocatedRemainingQuantity(80);
        campaign.setPendingQuantity(15);
        campaign.setSoldQuantity(20);
        campaign.setReleasedQuantity(0);

        SellerCampaignResponse response = SellerCampaignResponse.from(campaign);

        assertThat(response.id()).isEqualTo(campaignId);
        assertThat(response.sellerId()).isEqualTo(sellerId);
        assertThat(response.sellerName()).isEqualTo("Seller Name");
        assertThat(response.productId()).isEqualTo(productId);
        assertThat(response.productName()).isEqualTo("Widget");
        assertThat(response.productSku()).isEqualTo("SKU-001");
        assertThat(response.name()).isEqualTo("Flash Widget");
        assertThat(response.description()).isEqualTo("Campaign Desc");
        assertThat(response.campaignPrice()).isEqualByComparingTo("25.00");
        assertThat(response.requestedQuantity()).isEqualTo(100);
        assertThat(response.allocatedTotalQuantity()).isEqualTo(100);
        assertThat(response.allocatedRemainingQuantity()).isEqualTo(80);
        assertThat(response.pendingQuantity()).isEqualTo(15);
        assertThat(response.soldQuantity()).isEqualTo(20);
        assertThat(response.releasedQuantity()).isEqualTo(0);
        assertThat(response.perCustomerLimit()).isEqualTo(3);
        assertThat(response.status()).isEqualTo(CampaignStatus.ACTIVE);
        assertThat(response.startsAt()).isEqualTo(STARTS_AT);
        assertThat(response.endsAt()).isEqualTo(ENDS_AT);

        Set<String> componentNames = Arrays.stream(SellerCampaignResponse.class.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(Collectors.toSet());
        assertThat(componentNames).doesNotContain("idempotencyKey");
    }

    @Test
    @DisplayName("PublicCampaignResponse — calculates availableQuantity and excludes internal accounting fields")
    void publicCampaignResponse_calculatesAvailableAndHidesInternalFields() {
        UserAccount seller = new UserAccount("seller@test.io", "hash", "Seller Name", UserRole.SELLER);
        Product product = new Product(seller, "SKU-002", "Gadget", "Gadget Desc", "Tech", new BigDecimal("99.00"), null);
        UUID productId = UUID.randomUUID();
        product.setId(productId);

        FlashSaleCampaign campaign = new FlashSaleCampaign(
                seller, product, "Gadget Flash", "Flash Desc",
                new BigDecimal("0.00"), 50, 2, "idem-pub-001", STARTS_AT, ENDS_AT
        );
        UUID campaignId = UUID.randomUUID();
        campaign.setId(campaignId);
        campaign.setStatus(CampaignStatus.ACTIVE);
        campaign.setAllocatedTotalQuantity(50);
        campaign.setAllocatedRemainingQuantity(40);
        campaign.setPendingQuantity(12);
        campaign.setSoldQuantity(10);
        campaign.setReleasedQuantity(0);

        PublicCampaignResponse response = PublicCampaignResponse.from(campaign);

        assertThat(response.id()).isEqualTo(campaignId);
        assertThat(response.productId()).isEqualTo(productId);
        assertThat(response.productName()).isEqualTo("Gadget");
        assertThat(response.productDescription()).isEqualTo("Gadget Desc");
        assertThat(response.name()).isEqualTo("Gadget Flash");
        assertThat(response.description()).isEqualTo("Flash Desc");
        assertThat(response.campaignPrice()).isEqualByComparingTo("0.00");
        assertThat(response.availableQuantity()).isEqualTo(28); // 40 - 12
        assertThat(response.perCustomerLimit()).isEqualTo(2);
        assertThat(response.startsAt()).isEqualTo(STARTS_AT);
        assertThat(response.endsAt()).isEqualTo(ENDS_AT);

        // Verify clamping when pendingQuantity exceeds allocatedRemainingQuantity
        campaign.setAllocatedRemainingQuantity(5);
        campaign.setPendingQuantity(10);
        assertThat(PublicCampaignResponse.from(campaign).availableQuantity()).isEqualTo(0);

        Set<String> componentNames = Arrays.stream(PublicCampaignResponse.class.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(Collectors.toSet());
        assertThat(componentNames).doesNotContain(
                "sellerId",
                "sellerName",
                "requestedQuantity",
                "allocatedTotalQuantity",
                "allocatedRemainingQuantity",
                "pendingQuantity",
                "soldQuantity",
                "releasedQuantity",
                "status",
                "idempotencyKey"
        );
    }

    @Test
    @DisplayName("ReservationResponse — maps all reservation fields")
    void reservationResponse_mapsFields() {
        UserAccount seller = new UserAccount("seller@test.io", "hash", "Seller", UserRole.SELLER);
        UserAccount customer = new UserAccount("cust@test.io", "hash", "Customer", UserRole.CUSTOMER);
        UUID customerId = UUID.randomUUID();
        customer.setId(customerId);

        Product product = new Product(seller, "SKU-003", "Item", null, "Tech", new BigDecimal("20.00"), null);
        FlashSaleCampaign campaign = new FlashSaleCampaign(
                seller, product, "Item Sale", null,
                new BigDecimal("15.00"), 30, 5, "idem-camp-003", STARTS_AT, ENDS_AT
        );
        UUID campaignId = UUID.randomUUID();
        campaign.setId(campaignId);

        Instant expiresAt = Instant.now().plus(10, ChronoUnit.MINUTES);
        FlashSaleReservation reservation = new FlashSaleReservation(
                campaign, customer, 2, "res-idem-001", expiresAt
        );
        UUID reservationId = UUID.randomUUID();
        reservation.setId(reservationId);
        reservation.setStatus(ReservationStatus.CONFIRMED);

        ReservationResponse response = ReservationResponse.from(reservation);

        assertThat(response.id()).isEqualTo(reservationId);
        assertThat(response.campaignId()).isEqualTo(campaignId);
        assertThat(response.campaignName()).isEqualTo("Item Sale");
        assertThat(response.customerId()).isEqualTo(customerId);
        assertThat(response.quantity()).isEqualTo(2);
        assertThat(response.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(response.expiresAt()).isEqualTo(expiresAt);

        Set<String> componentNames = Arrays.stream(ReservationResponse.class.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(Collectors.toSet());
        assertThat(componentNames).doesNotContain("idempotencyKey");
    }
}
