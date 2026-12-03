package com.skuad.procurement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VendorUpdateRequest(
        @NotBlank(message = "공급사 코드를 입력해 주세요.")
        @Pattern(regexp = "(?s)(?!active-options\\z).*",
                message = "사용할 수 없는 공급사 코드입니다.")
        String vendorCode,

        @NotBlank(message = "공급사 이름을 입력해 주세요.")
        String name,

        String contactPerson,
        String phone,
        String address
) {
}
