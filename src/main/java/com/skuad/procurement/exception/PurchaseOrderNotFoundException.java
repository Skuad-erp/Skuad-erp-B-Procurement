package com.skuad.procurement.exception;

public class PurchaseOrderNotFoundException extends RuntimeException {
    public PurchaseOrderNotFoundException() {
        super("구매 주문을 찾을 수 없습니다.");
    }
}
