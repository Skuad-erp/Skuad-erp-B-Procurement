package com.skuad.procurement.dto;

import jakarta.validation.constraints.NotNull;

public record VendorActivationRequest(
        @NotNull(message = "활성 상태를 입력해 주세요.")
        Boolean active
) {
}
