package com.skuad.procurement.dto;

import java.math.BigDecimal;

public record PurchaseOrderLineResponse(
        int lineNo,
        String sku,
        String itemName,
        String unit,
        BigDecimal unitPrice,
        int orderedQuantity,
        int receivedQuantity,
        BigDecimal lineAmount
) {
}