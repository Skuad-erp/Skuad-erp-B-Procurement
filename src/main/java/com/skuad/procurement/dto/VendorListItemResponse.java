package com.skuad.procurement.dto;

public record VendorListItemResponse(
        String vendorCode,
        String name,
        boolean active,
        String contactPerson,
        String phone,
        String address
) {
}
