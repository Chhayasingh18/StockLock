package com.stocklock.inventory.dto;

import java.util.UUID;

public record PublicStockResponse(
        UUID productId,
        int availableQuantity,
        boolean inStock
) {
    public static PublicStockResponse of(UUID productId, int availableQuantity) {
        return new PublicStockResponse(productId, availableQuantity, availableQuantity > 0);
    }
}
