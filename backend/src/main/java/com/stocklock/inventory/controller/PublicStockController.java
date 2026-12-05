package com.stocklock.inventory.controller;

import com.stocklock.inventory.dto.PublicStockResponse;
import com.stocklock.inventory.service.InventoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products/{productId}/stock")
public class PublicStockController {

    private final InventoryService inventoryService;

    public PublicStockController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public ResponseEntity<PublicStockResponse> getPublicStock(@PathVariable UUID productId) {
        PublicStockResponse response = inventoryService.getPublicStock(productId);
        return ResponseEntity.ok(response);
    }
}
