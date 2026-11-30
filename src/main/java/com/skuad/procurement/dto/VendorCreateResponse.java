package com.skuad.procurement.dto;

public record VendorCreateResponse(
        String vendorCode,
        String name,
        boolean active
) {
}
