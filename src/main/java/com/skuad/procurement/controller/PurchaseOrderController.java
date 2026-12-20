package com.skuad.procurement.controller;

import com.skuad.procurement.client.inventory.InventoryStockChangeRequest.Actor;
import com.skuad.procurement.dto.*;
import com.skuad.procurement.service.PurchaseOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@RequestMapping("/api/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    @PostMapping
    public ResponseEntity<ApiResponse<PurchaseOrderCreateResponse>> createDraft(
            @Valid @RequestBody PurchaseOrderCreateRequest request,
            @AuthenticationPrincipal Jwt user
    ) {
        PurchaseOrderCreateResponse response = purchaseOrderService.createDraft(
                request, user.getSubject(), user.getClaimAsString("name"));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response));
    }

    @PatchMapping("/{poNumber}")
    public ApiResponse<PurchaseOrderDetailResponse> updateDraft(
            @PathVariable("poNumber") String poNumber,
            @Valid @RequestBody PurchaseOrderUpdateRequest request
    ) {
        return ApiResponse.success(purchaseOrderService.updateDraft(poNumber, request));
    }

    @PostMapping("/{poNumber}/confirm")
    public ApiResponse<PurchaseOrderDetailResponse> confirmDraft(
            @PathVariable("poNumber") String poNumber,
            @AuthenticationPrincipal Jwt user
    ) {
        PurchaseOrderDetailResponse response = purchaseOrderService.confirmDraft(
                poNumber, user.getSubject(), user.getClaimAsString("name"));
        return ApiResponse.success(response);
    }

    @PostMapping("/{poNumber}/receive")
    public ApiResponse<PurchaseOrderDetailResponse> receivePurchaseOrder(
            @PathVariable("poNumber") String poNumber,
            @Valid @RequestBody PurchaseOrderReceiveRequest request,
            @AuthenticationPrincipal Jwt user
    ) {
        Actor actor = new Actor(user.getSubject(), user.getClaimAsString("name"));
        return ApiResponse.success(purchaseOrderService.receivePurchaseOrder(poNumber, request, actor));
    }

    @PostMapping("/{poNumber}/cancel")
    public ApiResponse<PurchaseOrderDetailResponse> cancelPurchaseOrder(
            @PathVariable("poNumber") String poNumber
    ) {
        return ApiResponse.success(purchaseOrderService.cancelPurchaseOrder(poNumber));
    }

    @GetMapping
    public ApiResponse<PageResponse<PurchaseOrderListItemResponse>> listPurchaseOrders(
            @Valid @ModelAttribute PurchaseOrderListRequest request
    ) {
        return ApiResponse.success(purchaseOrderService.listPurchaseOrders(request));
    }

    @GetMapping("/summary")
    public ApiResponse<PurchaseOrderSummaryResponse> getPurchaseOrderSummary() {
        return ApiResponse.success(purchaseOrderService.getPurchaseOrderSummary());
    }

    @GetMapping("/{poNumber}")
    public ApiResponse<PurchaseOrderDetailResponse> getPurchaseOrder(
            @PathVariable("poNumber") String poNumber
    ) {
        return ApiResponse.success(purchaseOrderService.getPurchaseOrder(poNumber));
    }
}
