package com.stocklock.product;

import com.stocklock.flashsale.entity.CampaignStatus;
import com.stocklock.flashsale.entity.FlashSaleCampaign;
import com.stocklock.flashsale.repository.FlashSaleCampaignRepository;
import com.stocklock.product.entity.Product;
import com.stocklock.product.exception.InvalidProductImageException;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.product.service.ProductImageStorageService;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("Product Image Upload, Replacement, Deletion & Campaign DTO Integration Test")
class ProductImageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private FlashSaleCampaignRepository campaignRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private ProductImageStorageService productImageStorageService;

    private UserAccount sellerA;
    private Product productA;
    private FlashSaleCampaign activeCampaign;
    private String sellerAToken;
    private String sellerBToken;
    private String customerToken;

    @BeforeEach
    void setUp() {
        sellerA = userAccountRepository.save(
                new UserAccount("img.sellera@stocklock.test", passwordEncoder.encode("Secret123!"), "Seller A", UserRole.SELLER));
        UserAccount sellerB = userAccountRepository.save(
                new UserAccount("img.sellerb@stocklock.test", passwordEncoder.encode("Secret123!"), "Seller B", UserRole.SELLER));
        UserAccount customer = userAccountRepository.save(
                new UserAccount("img.customer@stocklock.test", passwordEncoder.encode("Secret123!"), "Customer", UserRole.CUSTOMER));

        productA = productRepository.save(new Product(
                sellerA, "IMG-SKU-01", "Studio Headphones", "Over-ear", "Audio", new BigDecimal("4999.00"), null));

        Instant now = Instant.now();
        activeCampaign = new FlashSaleCampaign(
                sellerA,
                productA,
                "Audio Drop",
                "Limited drop",
                new BigDecimal("3499.00"),
                10,
                2,
                "img-camp-idem-1",
                now.minus(5, ChronoUnit.MINUTES),
                now.plus(2, ChronoUnit.HOURS)
        );
        activeCampaign.setStatus(CampaignStatus.ACTIVE);
        activeCampaign.setAllocatedTotalQuantity(10);
        activeCampaign.setAllocatedRemainingQuantity(10);
        activeCampaign = campaignRepository.save(activeCampaign);

        sellerAToken = jwtTokenProvider.generateToken(sellerA.getId(), sellerA.getEmail(), sellerA.getRole());
        sellerBToken = jwtTokenProvider.generateToken(sellerB.getId(), sellerB.getEmail(), sellerB.getRole());
        customerToken = jwtTokenProvider.generateToken(customer.getId(), customer.getEmail(), customer.getRole());
    }

    @Test
    @DisplayName("Seller uploads, replaces, and deletes image; public product and campaign DTOs reflect imageUrl")
    void sellerUploadReplaceDeleteAndPublicRetrieval() throws Exception {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile file1 = new MockMultipartFile("file", "photo1.png", "image/png", pngBytes);

        when(productImageStorageService.uploadProductImage(eq(sellerA.getId()), eq(productA.getId()), any()))
                .thenReturn(new ProductImageStorageService.ImageUploadResult(
                        "https://res.cloudinary.com/demo/image/upload/v1/stocklock/first.png",
                        "stocklock/products/first"));

        mockMvc.perform(multipart("/api/v1/seller/products/{id}/image", productA.getId())
                        .file(file1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl", is("https://res.cloudinary.com/demo/image/upload/v1/stocklock/first.png")));

        // Verify public product & public flash-sale campaign return the image URL
        mockMvc.perform(get("/api/v1/products/{id}", productA.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl", is("https://res.cloudinary.com/demo/image/upload/v1/stocklock/first.png")));

        mockMvc.perform(get("/api/v1/flash-sales/campaigns/{id}", activeCampaign.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productImageUrl", is("https://res.cloudinary.com/demo/image/upload/v1/stocklock/first.png")));

        // Replace image -> old publicId should be deleted
        when(productImageStorageService.uploadProductImage(eq(sellerA.getId()), eq(productA.getId()), any()))
                .thenReturn(new ProductImageStorageService.ImageUploadResult(
                        "https://res.cloudinary.com/demo/image/upload/v2/stocklock/second.png",
                        "stocklock/products/second"));

        MockMultipartFile file2 = new MockMultipartFile("file", "photo2.png", "image/png", pngBytes);
        mockMvc.perform(multipart("/api/v1/seller/products/{id}/image", productA.getId())
                        .file(file2)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl", is("https://res.cloudinary.com/demo/image/upload/v2/stocklock/second.png")));

        verify(productImageStorageService).deleteImage("stocklock/products/first");

        // Delete image -> imageUrl cleared and second publicId deleted
        mockMvc.perform(delete("/api/v1/seller/products/{id}/image", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl", nullValue()));

        verify(productImageStorageService).deleteImage("stocklock/products/second");
        Product reloaded = productRepository.findById(productA.getId()).orElseThrow();
        assertThat(reloaded.getImageUrl()).isNull();
        assertThat(reloaded.getImagePublicId()).isNull();
    }

    @Test
    @DisplayName("Rejects guest, customer, and non-owner seller image upload/delete")
    void enforcesAuthAndOwnershipOnImageEndpoints() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "p.png", "image/png", new byte[]{1, 2, 3});

        mockMvc.perform(multipart("/api/v1/seller/products/{id}/image", productA.getId()).file(file))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(multipart("/api/v1/seller/products/{id}/image", productA.getId())
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(multipart("/api/v1/seller/products/{id}/image", productA.getId())
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerBToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/seller/products/{id}/image", productA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerBToken))
                .andExpect(status().isForbidden());

        verify(productImageStorageService, never()).uploadProductImage(any(), any(), any());
    }

    @Test
    @DisplayName("Returns 400 Bad Request when image validation fails")
    void returns400OnInvalidImage() throws Exception {
        MockMultipartFile badFile = new MockMultipartFile("file", "bad.txt", "text/plain", "hello".getBytes());

        when(productImageStorageService.uploadProductImage(eq(sellerA.getId()), eq(productA.getId()), any()))
                .thenThrow(new InvalidProductImageException("Unsupported or invalid image file. Allowed formats: JPEG, PNG, WebP."));

        mockMvc.perform(multipart("/api/v1/seller/products/{id}/image", productA.getId())
                        .file(badFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sellerAToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Unsupported or invalid image file. Allowed formats: JPEG, PNG, WebP.")));
    }
}
