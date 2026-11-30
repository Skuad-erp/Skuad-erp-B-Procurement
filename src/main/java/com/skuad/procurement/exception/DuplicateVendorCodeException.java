package com.skuad.procurement.exception;

public class DuplicateVendorCodeException extends RuntimeException {

    public DuplicateVendorCodeException(){
        super("이미 등록된 공급사 코드입니다.");
    }
}
