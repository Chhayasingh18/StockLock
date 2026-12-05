package com.stocklock.product.service;

import com.stocklock.product.exception.ImageStorageException;
import com.stocklock.product.exception.InvalidProductImageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CloudinaryProductImageStorageServiceTest {

    @Test
    @DisplayName("Detects valid JPEG, PNG, and WebP magic bytes")
    void detectsSupportedMagicBytes() {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P'};

        assertThat(CloudinaryProductImageStorageService.detectImageExtension(jpeg)).isEqualTo("jpg");
        assertThat(CloudinaryProductImageStorageService.detectImageExtension(png)).isEqualTo("png");
        assertThat(CloudinaryProductImageStorageService.detectImageExtension(webp)).isEqualTo("webp");
    }

    @Test
    @DisplayName("Rejects spoofed filename/MIME with invalid magic bytes")
    void rejectsSpoofedImageFile() {
        CloudinaryProductImageStorageService service = new CloudinaryProductImageStorageService(
                true, "demo-cloud", "demo-key", "super-secret-value", "stocklock/products", 2_097_152L);

        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "evil.jpg", "image/jpeg", "not-actually-a-jpeg-image".getBytes());

        assertThatThrownBy(() -> service.uploadProductImage(UUID.randomUUID(), UUID.randomUUID(), spoofed))
                .isInstanceOf(InvalidProductImageException.class)
                .hasMessageContaining("JPEG, PNG, WebP");
    }

    @Test
    @DisplayName("Rejects empty file and files larger than 2 MB")
    void rejectsEmptyAndOversizedFiles() {
        CloudinaryProductImageStorageService service = new CloudinaryProductImageStorageService(
                true, "demo-cloud", "demo-key", "super-secret-value", "stocklock/products", 2_097_152L);

        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> service.uploadProductImage(UUID.randomUUID(), UUID.randomUUID(), empty))
                .isInstanceOf(InvalidProductImageException.class);

        byte[] oversizedBytes = new byte[2_097_153];
        oversizedBytes[0] = (byte) 0xFF;
        oversizedBytes[1] = (byte) 0xD8;
        oversizedBytes[2] = (byte) 0xFF;
        MockMultipartFile oversized = new MockMultipartFile("file", "big.jpg", "image/jpeg", oversizedBytes);

        assertThatThrownBy(() -> service.uploadProductImage(UUID.randomUUID(), UUID.randomUUID(), oversized))
                .isInstanceOf(InvalidProductImageException.class)
                .hasMessageContaining("2 MB");
    }

    @Test
    @DisplayName("Throws safe ImageStorageException without exposing credentials when unconfigured")
    void throwsSafeExceptionWhenUnconfigured() {
        CloudinaryProductImageStorageService service = new CloudinaryProductImageStorageService(
                false, "", "", "", "stocklock/products", 2_097_152L);

        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile validPng = new MockMultipartFile("file", "photo.png", "image/png", png);

        assertThatThrownBy(() -> service.uploadProductImage(UUID.randomUUID(), UUID.randomUUID(), validPng))
                .isInstanceOf(ImageStorageException.class)
                .hasMessageContaining("not configured");
    }

    @Test
    @DisplayName("Destroy request includes invalidate=true and does not send apiSecret")
    void destroyRequestIncludesInvalidateTrue() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.cloudinary.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        CloudinaryProductImageStorageService service = new CloudinaryProductImageStorageService(
                builder.build(), true, "demo-cloud", "demo-key", "super-secret-value", "stocklock/products", 2_097_152L);

        server.expect(requestTo("https://api.cloudinary.com/v1_1/demo-cloud/image/destroy"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(containsString("invalidate=true")))
                .andExpect(content().string(containsString("public_id=stocklock%2Fproducts%2Fimg-1")))
                .andExpect(content().string(containsString("api_key=demo-key")))
                .andExpect(content().string(containsString("signature=")))
                .andExpect(content().string(not(containsString("super-secret-value"))))
                .andRespond(withSuccess("{\"result\":\"ok\"}", MediaType.APPLICATION_JSON));

        assertThatCode(() -> service.deleteImage("stocklock/products/img-1"))
                .doesNotThrowAnyException();

        server.verify();
    }

    @Test
    @DisplayName("Destroy request swallows RestClient errors gracefully during cleanup")
    void destroyRequestHandlesProviderErrorGracefully() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.cloudinary.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        CloudinaryProductImageStorageService service = new CloudinaryProductImageStorageService(
                builder.build(), true, "demo-cloud", "demo-key", "super-secret-value", "stocklock/products", 2_097_152L);

        server.expect(requestTo("https://api.cloudinary.com/v1_1/demo-cloud/image/destroy"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatCode(() -> service.deleteImage("stocklock/products/img-2"))
                .doesNotThrowAnyException();

        server.verify();
    }
}
