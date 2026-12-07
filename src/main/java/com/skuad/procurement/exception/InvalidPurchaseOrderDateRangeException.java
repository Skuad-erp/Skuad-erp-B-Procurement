package com.skuad.procurement.exception;

public class InvalidPurchaseOrderDateRangeException extends RuntimeException {

    public InvalidPurchaseOrderDateRangeException(String message) {
        super(message);
    }
}