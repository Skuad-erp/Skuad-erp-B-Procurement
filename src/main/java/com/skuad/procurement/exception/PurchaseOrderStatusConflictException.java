package com.skuad.procurement.exception;

public class PurchaseOrderStatusConflictException extends RuntimeException {

    public PurchaseOrderStatusConflictException() {
        super("초안 상태의 구매 주문만 수정할 수 있습니다.");
    }

    public PurchaseOrderStatusConflictException(String message) {
        super(message);
    }
}
