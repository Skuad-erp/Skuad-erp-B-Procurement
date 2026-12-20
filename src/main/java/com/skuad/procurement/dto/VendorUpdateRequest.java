package com.skuad.procurement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VendorUpdateRequest(
        @NotBlank(message = "공급사 코드를 입력해 주세요.")
        @Pattern(regexp = "VD-[0-9]{3,}",
                message = "공급사 코드는 VD- 뒤에 숫자 3자리 이상을 입력해 주세요. 예: VD-001")
        String vendorCode,

        @NotBlank(message = "공급사 이름을 입력해 주세요.")
        String name,

        String contactPerson,
        String phone,
        String address
) {
}
