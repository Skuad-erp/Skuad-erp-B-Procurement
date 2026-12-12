package com.skuad.procurement.controller;

import com.skuad.procurement.dto.ApiResponse;
import com.skuad.procurement.dto.PurchaseOrderDashboardResponse;
import com.skuad.procurement.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@RequestMapping("/api/procurement/dashboard")
@RequiredArgsConstructor
public class ProcurementDashboardController {

    private final PurchaseOrderService purchaseOrderService;

    @GetMapping
    public ApiResponse<PurchaseOrderDashboardResponse> getDashboard() {
        PurchaseOrderDashboardResponse response = purchaseOrderService.getPurchaseOrderDashboard();
        return ApiResponse.success(response);
    }
}