package com.stocklock.flashsale.controller;

import com.stocklock.flashsale.dto.PublicCampaignResponse;
import com.stocklock.flashsale.service.FlashSaleCampaignService;
import com.stocklock.product.dto.PagedResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/flash-sales/campaigns")
public class PublicFlashSaleController {

    private final FlashSaleCampaignService campaignService;

    public PublicFlashSaleController(FlashSaleCampaignService campaignService) {
        this.campaignService = campaignService;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<PublicCampaignResponse>> getActiveCampaigns(
            @PageableDefault(size = 20, sort = "startsAt", direction = Sort.Direction.ASC) Pageable pageable) {
        PagedResponse<PublicCampaignResponse> response = campaignService.getActiveCampaigns(pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PublicCampaignResponse> getActiveCampaignById(@PathVariable UUID id) {
        PublicCampaignResponse response = campaignService.getPublicActiveCampaign(id);
        return ResponseEntity.ok(response);
    }
}
