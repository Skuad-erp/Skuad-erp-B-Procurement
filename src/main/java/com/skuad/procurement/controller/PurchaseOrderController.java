package com.skuad.procurement.controller;

import com.skuad.procurement.dto.*;
import com.skuad.procurement.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.ModelAttribute;


@RestController
@Profile("postgres")
@RequestMapping("/api/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    @GetMapping
    public ApiResponse<PageResponse<PurchaseOrderListItemResponse>> listPurchaseOrders(
            @Valid @ModelAttribute PurchaseOrderListRequest request
    ){
        return ApiResponse.success(purchaseOrderService.listPurchaseOrders(request));
    }

    @GetMapping("/summary")
    public ApiResponse<PurchaseOrderSummaryResponse> getPurchaseOrderSummary() {
        return ApiResponse.success(purchaseOrderService.getPurchaseOrderSummary());
    }

    @GetMapping("/{poNumber}")
    public ApiResponse<PurchaseOrderDetailResponse> getPurchaseOrder(
            @PathVariable("poNumber") String poNumber
    ){
        return ApiResponse.success(purchaseOrderService.getPurchaseOrder(poNumber));
    }
}
