package com.stocklock.inventory.controller;

import com.stocklock.inventory.dto.AdjustInventoryRequest;
import com.stocklock.inventory.dto.InitializeInventoryRequest;
import com.stocklock.inventory.dto.InventoryResponse;
import com.stocklock.inventory.service.InventoryService;
import com.stocklock.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/seller/products/{productId}/inventory")
@PreAuthorize("hasRole('SELLER')")
public class SellerInventoryController {

    private final InventoryService inventoryService;

    public SellerInventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping
    public ResponseEntity<InventoryResponse> initializeInventory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID productId,
            @Valid @RequestBody InitializeInventoryRequest request) {
        InventoryResponse response = inventoryService.initializeInventory(principal.getId(), productId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<InventoryResponse> getSellerInventory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID productId) {
        InventoryResponse response = inventoryService.getSellerInventory(principal.getId(), productId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/adjust")
    public ResponseEntity<InventoryResponse> adjustInventory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID productId,
            @Valid @RequestBody AdjustInventoryRequest request) {
        InventoryResponse response = inventoryService.adjustInventory(principal.getId(), productId, request);
        return ResponseEntity.ok(response);
    }
}
