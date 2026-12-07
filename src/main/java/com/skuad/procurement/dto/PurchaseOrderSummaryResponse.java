package com.skuad.procurement.dto;

public record PurchaseOrderSummaryResponse(
        long totalCount,
        long draftCount,
        long confirmedCount,
        long delayedCount
) {
}
