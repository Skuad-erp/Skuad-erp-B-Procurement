package com.skuad.procurement.exception;

import lombok.Getter;

@Getter
public class InvalidPurchaseOrderInputException extends RuntimeException {

    private final String field;

    public InvalidPurchaseOrderInputException(String field, String message) {
        super(message);
        this.field = field;
    }
}
