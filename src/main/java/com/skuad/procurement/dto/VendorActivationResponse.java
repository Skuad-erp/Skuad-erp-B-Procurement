package com.skuad.procurement.dto;

public record VendorActivationResponse(
        String vendorCode,
        boolean active
) {
}
