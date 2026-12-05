package com.stocklock.product.service;

import com.stocklock.product.exception.ImageStorageException;
import com.stocklock.product.exception.InvalidProductImageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class CloudinaryProductImageStorageService implements ProductImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryProductImageStorageService.class);
    private static final long DEFAULT_MAX_FILE_SIZE_BYTES = 2L * 1024 * 1024;

    private final RestClient restClient;
    private final boolean enabled;
    private final String cloudName;
    private final String apiKey;
    private final String apiSecret;
    private final String folder;
    private final long maxFileSizeBytes;

    @Autowired
    public CloudinaryProductImageStorageService(
            @Value("${stocklock.storage.cloudinary.enabled:true}") boolean enabled,
            @Value("${stocklock.storage.cloudinary.cloud-name:}") String cloudName,
            @Value("${stocklock.storage.cloudinary.api-key:}") String apiKey,
            @Value("${stocklock.storage.cloudinary.api-secret:}") String apiSecret,
            @Value("${stocklock.storage.cloudinary.folder:stocklock/products}") String folder,
            @Value("${stocklock.storage.cloudinary.max-file-size-bytes:2097152}") long maxFileSizeBytes) {
        this(RestClient.create("https://api.cloudinary.com"),
                enabled, cloudName, apiKey, apiSecret, folder, maxFileSizeBytes);
    }

    CloudinaryProductImageStorageService(
            RestClient restClient,
            boolean enabled,
            String cloudName,
            String apiKey,
            String apiSecret,
            String folder,
            long maxFileSizeBytes) {
        this.restClient = restClient;
        this.enabled = enabled;
        this.cloudName = cloudName != null ? cloudName.trim() : "";
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.apiSecret = apiSecret != null ? apiSecret.trim() : "";
        this.folder = (folder != null && !folder.isBlank()) ? folder.trim() : "stocklock/products";
        this.maxFileSizeBytes = maxFileSizeBytes > 0 ? maxFileSizeBytes : DEFAULT_MAX_FILE_SIZE_BYTES;
    }

    @Override
    public ImageUploadResult uploadProductImage(UUID sellerId, UUID productId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidProductImageException("Image file is required");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new InvalidProductImageException("Unable to read uploaded image file");
        }

        if (bytes.length == 0) {
            throw new InvalidProductImageException("Image file must not be empty");
        }
        if (bytes.length > maxFileSizeBytes) {
            throw new InvalidProductImageException("Image file size must not exceed 2 MB");
        }

        String extension = detectImageExtension(bytes);
        ensureConfigured();

        String publicId = folder + "/seller-" + sellerId + "/product-" + productId + "-" + UUID.randomUUID();
        long timestamp = Instant.now().getEpochSecond();

        Map<String, String> paramsToSign = new TreeMap<>();
        paramsToSign.put("public_id", publicId);
        paramsToSign.put("timestamp", String.valueOf(timestamp));
        String signature = signParams(paramsToSign);

        ByteArrayResource fileResource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "product." + extension;
            }
        };

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", fileResource);
        body.add("api_key", apiKey);
        body.add("timestamp", String.valueOf(timestamp));
        body.add("public_id", publicId);
        body.add("signature", signature);

        try {
            Map<String, Object> response = restClient.post()
                    .uri("/v1_1/{cloudName}/image/upload", cloudName)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (response == null || !(response.get("secure_url") instanceof String secureUrl) || secureUrl.isBlank()) {
                throw new ImageStorageException("Image upload failed: invalid response from storage provider");
            }

            String returnedPublicId = response.get("public_id") instanceof String pid && !pid.isBlank()
                    ? pid
                    : publicId;

            return new ImageUploadResult(secureUrl, returnedPublicId);
        } catch (RestClientException ex) {
            log.warn("Cloudinary image upload failed for product {}: {}", productId, ex.getMessage());
            throw new ImageStorageException("Unable to upload image right now. Please try again later.", ex);
        }
    }

    @Override
    public void deleteImage(String publicId) {
        if (publicId == null || publicId.isBlank() || !isConfigured()) {
            return;
        }

        long timestamp = Instant.now().getEpochSecond();
        Map<String, String> paramsToSign = new TreeMap<>();
        paramsToSign.put("invalidate", "true");
        paramsToSign.put("public_id", publicId);
        paramsToSign.put("timestamp", String.valueOf(timestamp));
        String signature = signParams(paramsToSign);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("public_id", publicId);
        body.add("invalidate", "true");
        body.add("api_key", apiKey);
        body.add("timestamp", String.valueOf(timestamp));
        body.add("signature", signature);

        try {
            restClient.post()
                    .uri("/v1_1/{cloudName}/image/destroy", cloudName)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.warn("Cloudinary image cleanup failed for publicId {}: {}", publicId, ex.getMessage());
        }
    }

    static String detectImageExtension(byte[] bytes) {
        if (isJpeg(bytes)) {
            return "jpg";
        }
        if (isPng(bytes)) {
            return "png";
        }
        if (isWebp(bytes)) {
            return "webp";
        }
        throw new InvalidProductImageException("Unsupported or invalid image file. Allowed formats: JPEG, PNG, WebP.");
    }

    private static boolean isJpeg(byte[] bytes) {
        return bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
    }

    private static boolean isPng(byte[] bytes) {
        return bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A;
    }

    private static boolean isWebp(byte[] bytes) {
        return bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }

    private boolean isConfigured() {
        return enabled && !cloudName.isBlank() && !apiKey.isBlank() && !apiSecret.isBlank();
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            throw new ImageStorageException("Image upload storage is not configured on the server.");
        }
    }

    private String signParams(Map<String, String> sortedParams) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append('&');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        sb.append(apiSecret);

        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new ImageStorageException("Unable to sign storage request", e);
        }
    }
}
