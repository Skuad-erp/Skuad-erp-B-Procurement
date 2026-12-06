package com.skuad.procurement.controller;

import com.skuad.procurement.dto.ApiResponse;
import com.skuad.procurement.dto.PurchaseOrderDetailResponse;
import com.skuad.procurement.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres")
@RequestMapping("/api/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    @GetMapping("/{poNumber}")
    public ApiResponse<PurchaseOrderDetailResponse> getPurchaseOrder(
            @PathVariable("poNumber") String poNumber
    ){
        return ApiResponse.success(purchaseOrderService.getPurchaseOrder(poNumber));
    }
}
