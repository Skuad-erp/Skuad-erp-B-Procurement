package com.skuad.procurement.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public interface PurchaseOrderListRow {

    String getPoNumber();
    String getVendorCode();
    String getVendorName();
    LocalDateTime getCreatedAt();
    LocalDate getExpectedArrivalDate();
    long getLineCount();
    Long getTotalQuantity();
    String getTotalQuantityUnit();
    BigDecimal getTotalAmount();
    String getStatus();

}
