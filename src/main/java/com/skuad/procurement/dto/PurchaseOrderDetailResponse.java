package com.skuad.procurement.dto;

import com.skuad.procurement.entity.PurchaseOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record PurchaseOrderDetailResponse(
        String poNumber,
        String vendorCode,
        String vendorName,
        String targetWarehouseCode,
        PurchaseOrderStatus status,
        long version,
        LocalDate expectedArrivalDate,
        String note,
        String createdBy,
        String createdByName,
        LocalDateTime createdAt,
        String confirmedBy,
        String confirmedByName,
        LocalDate confirmedDate,
        LocalDateTime confirmedAt,
        String receivedBy,
        String receivedByName,
        LocalDate receivedDate,
        LocalDateTime receivedAt,
        BigDecimal totalAmount,
        List<PurchaseOrderLineResponse> lines
) {
}
