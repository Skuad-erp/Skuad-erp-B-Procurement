package com.skuad.procurement.dto;

import java.time.LocalDate;
import java.util.List;

public record PurchaseOrderDashboardResponse(
        long confirmedCount,
        long dueWithin7DaysCount,
        long delayedCount,
        List<DelayedOrder> delayedOrders
) {
    public record DelayedOrder(
            String poNumber,
            String orderType,
            String targetWarehouseCode,
            LocalDate expectedArrivalDate,
            String itemSummary,
            long delayDays
    ) {
    }
}