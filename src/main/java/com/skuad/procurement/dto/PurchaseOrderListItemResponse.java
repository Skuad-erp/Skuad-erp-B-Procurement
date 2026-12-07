package com.skuad.procurement.dto;

import com.skuad.procurement.entity.PurchaseOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PurchaseOrderListItemResponse(
        String poNumber,
        String vendorCode,
        String vendorName,
        LocalDateTime createdAt,
        LocalDate expectedArrivalDate,
        int lineCount,
        Long totalQuantity,
        String totalQuantityUnit,
        BigDecimal totalAmount,
        PurchaseOrderStatus status,
        boolean delayed



) {
}
