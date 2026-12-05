package com.stocklock.product.service;

import com.stocklock.product.dto.CreateProductRequest;
import com.stocklock.product.dto.PagedResponse;
import com.stocklock.product.dto.ProductResponse;
import com.stocklock.product.dto.UpdateProductRequest;
import com.stocklock.product.entity.Product;
import com.stocklock.product.exception.DuplicateSkuException;
import com.stocklock.product.exception.ProductNotFoundException;
import com.stocklock.product.repository.ProductRepository;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final UserAccountRepository userAccountRepository;
    private final ProductImageStorageService productImageStorageService;

    public ProductService(
            ProductRepository productRepository,
            UserAccountRepository userAccountRepository,
            ProductImageStorageService productImageStorageService) {
        this.productRepository = productRepository;
        this.userAccountRepository = userAccountRepository;
        this.productImageStorageService = productImageStorageService;
    }

    // =========================================================================
    // PUBLIC CUSTOMER METHODS
    // =========================================================================

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getActiveProducts(String name, String category, Pageable pageable) {
        String searchName = (name != null && !name.isBlank()) ? name.trim() : null;
        String searchCategory = (category != null && !category.isBlank()) ? category.trim() : null;

        Page<Product> productPage;
        if (searchName == null && searchCategory == null) {
            productPage = productRepository.findByActiveTrue(pageable);
        } else {
            Specification<Product> spec = buildActiveProductSearchSpec(searchName, searchCategory);
            productPage = productRepository.findAll(spec, pageable);
        }

        return PagedResponse.of(productPage.map(ProductResponse::from));
    }

    private static Specification<Product> buildActiveProductSearchSpec(String searchName, String searchCategory) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("active")));

            if (searchName != null) {
                String pattern = "%" + escapeLikePattern(searchName.toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.like(cb.lower(root.get("name")), pattern, '\\'));
            }

            if (searchCategory != null) {
                predicates.add(cb.equal(cb.lower(root.get("category")), searchCategory.toLowerCase(Locale.ROOT)));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLikePattern(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    @Transactional(readOnly = true)
    public ProductResponse getActiveProductById(UUID id) {
        Product product = productRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ProductNotFoundException("Product not found with id: " + id));

        return ProductResponse.from(product);
    }

    // =========================================================================
    // SELLER METHODS
    // =========================================================================

    @Transactional
    public ProductResponse createSellerProduct(UUID sellerId, CreateProductRequest request) {
        UserAccount seller = userAccountRepository.findById(sellerId)
                .orElseThrow(() -> new AccessDeniedException("Seller account not found"));

        if (seller.getRole() != UserRole.SELLER || !seller.isEnabled()) {
            throw new AccessDeniedException("User is not authorized as an active seller");
        }

        String normalizedSku = request.sku().trim();
        if (productRepository.existsBySellerIdAndSku(sellerId, normalizedSku)) {
            throw new DuplicateSkuException("SKU already exists for this seller: " + normalizedSku);
        }

        Product product = new Product(
                seller,
                normalizedSku,
                request.name().trim(),
                request.description(),
                request.category().trim(),
                request.price(),
                request.imageUrl()
        );

        try {
            product = productRepository.save(product);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateSkuException("SKU already exists for this seller: " + normalizedSku);
        }

        return ProductResponse.from(product);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getSellerProducts(UUID sellerId, Pageable pageable) {
        Page<Product> productPage = productRepository.findBySellerId(sellerId, pageable);
        return PagedResponse.of(productPage.map(ProductResponse::from));
    }

    @Transactional(readOnly = true)
    public ProductResponse getSellerProductById(UUID sellerId, UUID productId) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);
        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse updateSellerProduct(UUID sellerId, UUID productId, UpdateProductRequest request) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);

        String normalizedSku = request.sku().trim();
        if (!product.getSku().equals(normalizedSku) &&
                productRepository.existsBySellerIdAndSkuAndIdNot(sellerId, normalizedSku, productId)) {
            throw new DuplicateSkuException("SKU already exists for this seller: " + normalizedSku);
        }

        String previousPublicId = product.getImagePublicId();
        boolean imageUrlChanged = !Objects.equals(product.getImageUrl(), request.imageUrl());

        product.setSku(normalizedSku);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setCategory(request.category().trim());
        product.setPrice(request.price());
        product.setImageUrl(request.imageUrl());
        if (imageUrlChanged) {
            product.setImagePublicId(null);
        }

        try {
            product = productRepository.save(product);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateSkuException("SKU already exists for this seller: " + normalizedSku);
        }

        if (imageUrlChanged && previousPublicId != null && !previousPublicId.isBlank()) {
            productImageStorageService.deleteImage(previousPublicId);
        }

        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse uploadSellerProductImage(UUID sellerId, UUID productId, MultipartFile file) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);
        String previousPublicId = product.getImagePublicId();

        ProductImageStorageService.ImageUploadResult uploadResult =
                productImageStorageService.uploadProductImage(sellerId, productId, file);

        product.setImageUrl(uploadResult.secureUrl());
        product.setImagePublicId(uploadResult.publicId());

        try {
            product = productRepository.saveAndFlush(product);
        } catch (RuntimeException ex) {
            productImageStorageService.deleteImage(uploadResult.publicId());
            throw ex;
        }

        if (previousPublicId != null && !previousPublicId.isBlank()
                && !previousPublicId.equals(uploadResult.publicId())) {
            productImageStorageService.deleteImage(previousPublicId);
        }

        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse deleteSellerProductImage(UUID sellerId, UUID productId) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);
        String previousPublicId = product.getImagePublicId();

        product.setImageUrl(null);
        product.setImagePublicId(null);
        product = productRepository.saveAndFlush(product);

        if (previousPublicId != null && !previousPublicId.isBlank()) {
            productImageStorageService.deleteImage(previousPublicId);
        }

        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse updateSellerProductStatus(UUID sellerId, UUID productId, boolean active) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);
        product.setActive(active);
        product = productRepository.save(product);
        return ProductResponse.from(product);
    }

    @Transactional
    public void deactivateSellerProduct(UUID sellerId, UUID productId) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);
        product.setActive(false);
        productRepository.save(product);
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private Product findAndVerifySellerOwnership(UUID sellerId, UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found with id: " + productId));

        if (!product.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to access or modify this product");
        }

        return product;
    }
}
