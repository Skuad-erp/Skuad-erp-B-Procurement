package com.skuad.procurement.dto;

public record VendorDetailResponse(
        String vendorCode,
        String name,
        String contactPerson,
        String phone,
        String address,
        boolean active
) {
}
