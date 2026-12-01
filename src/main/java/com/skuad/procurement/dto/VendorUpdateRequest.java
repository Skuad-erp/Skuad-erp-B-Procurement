package com.skuad.procurement.dto;

import jakarta.validation.constraints.NotBlank;

public record VendorUpdateRequest(
        @NotBlank(message = "공급사 코드를 입력해 주세요.")
        String vendorCode,

        @NotBlank(message = "공급사 이름을 입력해 주세요.")
        String name,

        String contactPerson,
        String phone,
        String address
) {
}
