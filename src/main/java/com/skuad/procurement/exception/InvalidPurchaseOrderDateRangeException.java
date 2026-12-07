package com.skuad.procurement.exception;

import lombok.Getter;

@Getter
public class InvalidPurchaseOrderDateRangeException extends RuntimeException {

    private final String field;

    public InvalidPurchaseOrderDateRangeException(String field, String message) {
        super(message);
        this.field = field;
    }
}
