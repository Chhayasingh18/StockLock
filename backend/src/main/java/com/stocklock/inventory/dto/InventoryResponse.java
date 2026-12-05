package com.stocklock.inventory.dto;

import com.stocklock.inventory.entity.Inventory;

import java.time.Instant;
import java.util.UUID;

public record InventoryResponse(
        UUID productId,
        int onHandQuantity,
        int reservedQuantity,
        int availableQuantity,
        Instant updatedAt
) {
    public static InventoryResponse from(Inventory inventory) {
        int available = inventory.getOnHandQuantity() - inventory.getReservedQuantity();
        return new InventoryResponse(
                inventory.getProductId(),
                inventory.getOnHandQuantity(),
                inventory.getReservedQuantity(),
                available,
                inventory.getUpdatedAt()
        );
    }
}
