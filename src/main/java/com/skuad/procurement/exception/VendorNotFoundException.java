package com.skuad.procurement.exception;

public class VendorNotFoundException extends RuntimeException {
    public VendorNotFoundException() {
        super("공급사를 찾을 수 없습니다.");
    }
}
