package com.stocklock.flashsale.controller;

import com.stocklock.flashsale.dto.CreateCampaignRequest;
import com.stocklock.flashsale.dto.SellerCampaignResponse;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
import com.stocklock.product.dto.PagedResponse;
import com.stocklock.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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
@RequestMapping("/api/v1/seller/flash-sale/campaigns")
@PreAuthorize("hasRole('SELLER')")
public class SellerFlashSaleCampaignController {

    private final FlashSaleCampaignService campaignService;

    public SellerFlashSaleCampaignController(FlashSaleCampaignService campaignService) {
        this.campaignService = campaignService;
    }

    @PostMapping
    public ResponseEntity<SellerCampaignResponse> createCampaign(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateCampaignRequest request) {
        SellerCampaignResponse response = campaignService.createSellerCampaign(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<PagedResponse<SellerCampaignResponse>> getSellerCampaigns(
            @AuthenticationPrincipal UserPrincipal principal,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        PagedResponse<SellerCampaignResponse> response = campaignService.getSellerCampaigns(principal.getId(), pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<SellerCampaignResponse> getSellerCampaign(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        SellerCampaignResponse response = campaignService.getSellerCampaignResponse(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/schedule")
    public ResponseEntity<SellerCampaignResponse> scheduleCampaign(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        SellerCampaignResponse response = campaignService.scheduleSellerCampaign(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/activate")
    public ResponseEntity<SellerCampaignResponse> activateCampaign(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        SellerCampaignResponse response = campaignService.activateSellerCampaign(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<SellerCampaignResponse> cancelCampaign(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        SellerCampaignResponse response = campaignService.cancelSellerCampaign(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/end")
    public ResponseEntity<SellerCampaignResponse> endCampaign(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        SellerCampaignResponse response = campaignService.endSellerCampaign(principal.getId(), id);
        return ResponseEntity.ok(response);
    }
}
