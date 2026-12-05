package com.stocklock.inventory.service;

import com.stocklock.inventory.dto.AdjustInventoryRequest;
import com.stocklock.inventory.dto.InitializeInventoryRequest;
import com.stocklock.inventory.dto.InventoryResponse;
import com.stocklock.inventory.dto.PublicStockResponse;
import com.stocklock.inventory.entity.Inventory;
import com.stocklock.inventory.exception.IllegalInventoryAdjustmentException;
import com.stocklock.inventory.exception.InsufficientInventoryException;
import com.stocklock.inventory.exception.InventoryAlreadyExistsException;
import com.stocklock.inventory.exception.InventoryNotFoundException;
import com.stocklock.inventory.repository.InventoryRepository;
import com.stocklock.product.entity.Product;
import com.stocklock.product.exception.ProductNotFoundException;
import com.stocklock.product.repository.ProductRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final ProductRepository productRepository;

    public InventoryService(InventoryRepository inventoryRepository, ProductRepository productRepository) {
        this.inventoryRepository = inventoryRepository;
        this.productRepository = productRepository;
    }

    // =========================================================================
    // SELLER INVENTORY OPERATIONS
    // =========================================================================

    @Transactional
    public InventoryResponse initializeInventory(UUID sellerId, UUID productId, InitializeInventoryRequest request) {
        Product product = findAndVerifySellerOwnership(sellerId, productId);

        if (inventoryRepository.existsById(productId)) {
            throw new InventoryAlreadyExistsException("Inventory already initialized for product: " + productId);
        }

        Inventory inventory = new Inventory(product, request.onHandQuantity(), 0);

        try {
            inventory = inventoryRepository.saveAndFlush(inventory);
        } catch (DataIntegrityViolationException e) {
            throw new InventoryAlreadyExistsException("Inventory already initialized for product: " + productId);
        }

        return InventoryResponse.from(inventory);
    }

    @Transactional(readOnly = true)
    public InventoryResponse getSellerInventory(UUID sellerId, UUID productId) {
        findAndVerifySellerOwnership(sellerId, productId);

        Inventory inventory = inventoryRepository.findById(productId)
                .orElseThrow(() -> new InventoryNotFoundException("Inventory not found for product: " + productId));

        return InventoryResponse.from(inventory);
    }

    @Transactional
    public InventoryResponse adjustInventory(UUID sellerId, UUID productId, AdjustInventoryRequest request) {
        if (request.adjustmentQuantity() == null || request.adjustmentQuantity() == 0) {
            throw new IllegalArgumentException("Adjustment quantity cannot be zero");
        }

        findAndVerifySellerOwnership(sellerId, productId);

        Inventory inventory = inventoryRepository.findByProductIdWithPessimisticLock(productId)
                .orElseThrow(() -> new InventoryNotFoundException("Inventory not found for product: " + productId));

        long currentOnHand = inventory.getOnHandQuantity();
        long adjustment = request.adjustmentQuantity();
        long newOnHandLong = currentOnHand + adjustment;

        if (newOnHandLong > Integer.MAX_VALUE || newOnHandLong < 0) {
            throw new IllegalInventoryAdjustmentException(
                    "Adjustment quantity causes on-hand quantity to overflow or drop below zero"
            );
        }

        int newOnHand = (int) newOnHandLong;
        if (newOnHand < inventory.getReservedQuantity()) {
            throw new InsufficientInventoryException(
                    String.format("Cannot reduce on-hand quantity to %d because %d units are currently reserved",
                            newOnHand, inventory.getReservedQuantity())
            );
        }

        inventory.setOnHandQuantity(newOnHand);
        inventory = inventoryRepository.saveAndFlush(inventory);

        return InventoryResponse.from(inventory);
    }

    // =========================================================================
    // PUBLIC CUSTOMER STOCK OPERATION
    // =========================================================================

    @Transactional(readOnly = true)
    public PublicStockResponse getPublicStock(UUID productId) {
        productRepository.findByIdAndActiveTrue(productId)
                .orElseThrow(() -> new ProductNotFoundException("Active product not found with id: " + productId));

        Inventory inventory = inventoryRepository.findById(productId)
                .orElseThrow(() -> new InventoryNotFoundException("Inventory not found for product: " + productId));

        int available = inventory.getOnHandQuantity() - inventory.getReservedQuantity();
        return PublicStockResponse.of(productId, available);
    }

    // =========================================================================
    // OWNERSHIP VALIDATION
    // =========================================================================

    private Product findAndVerifySellerOwnership(UUID sellerId, UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found with id: " + productId));

        if (!product.getSeller().getId().equals(sellerId)) {
            throw new AccessDeniedException("You do not have permission to access or modify inventory for this product");
        }

        return product;
    }
}
