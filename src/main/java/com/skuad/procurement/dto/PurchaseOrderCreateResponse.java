package com.skuad.procurement.dto;

import com.skuad.procurement.entity.PurchaseOrderStatus;

public record PurchaseOrderCreateResponse(
        String poNumber,
        PurchaseOrderStatus status
) {
}