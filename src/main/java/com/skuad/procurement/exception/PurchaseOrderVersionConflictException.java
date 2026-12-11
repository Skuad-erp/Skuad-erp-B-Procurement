package com.skuad.procurement.exception;

public class PurchaseOrderVersionConflictException extends RuntimeException {

    public PurchaseOrderVersionConflictException() {
        super("다른 변경이 이미 저장되었습니다. 구매 주문을 다시 조회해 주세요.");
    }
}
