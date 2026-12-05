package com.stocklock.product.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

public interface ProductImageStorageService {

    record ImageUploadResult(String secureUrl, String publicId) {
    }

    ImageUploadResult uploadProductImage(UUID sellerId, UUID productId, MultipartFile file);

    void deleteImage(String publicId);
}
