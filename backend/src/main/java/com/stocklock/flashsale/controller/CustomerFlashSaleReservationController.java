package com.stocklock.flashsale.controller;

import com.stocklock.flashsale.dto.CreateReservationRequest;
import com.stocklock.flashsale.dto.ReservationCreationResult;
import com.stocklock.flashsale.dto.ReservationResponse;
import com.stocklock.flashsale.service.FlashSaleReservationService;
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
@RequestMapping("/api/v1/customer/flash-sales/reservations")
@PreAuthorize("hasRole('CUSTOMER')")
public class CustomerFlashSaleReservationController {

    private final FlashSaleReservationService reservationService;

    public CustomerFlashSaleReservationController(FlashSaleReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @PostMapping
    public ResponseEntity<ReservationResponse> createReservation(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateReservationRequest request) {
        ReservationCreationResult result = reservationService.createCustomerReservation(principal.getId(), request);
        HttpStatus status = result.newlyCreated() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.reservation());
    }

    @GetMapping
    public ResponseEntity<PagedResponse<ReservationResponse>> getCustomerReservations(
            @AuthenticationPrincipal UserPrincipal principal,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        PagedResponse<ReservationResponse> response = reservationService.getCustomerReservations(principal.getId(), pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReservationResponse> getCustomerReservation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        ReservationResponse response = reservationService.getCustomerReservationResponse(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/confirm")
    public ResponseEntity<ReservationResponse> confirmReservation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        ReservationResponse response = reservationService.confirmCustomerReservation(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ReservationResponse> cancelReservation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id) {
        ReservationResponse response = reservationService.cancelCustomerReservation(principal.getId(), id);
        return ResponseEntity.ok(response);
    }
}
