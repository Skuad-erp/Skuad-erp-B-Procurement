package com.skuad.procurement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.time.LocalDate;
import java.util.List;

public record PurchaseOrderCreateRequest(
        @NotBlank(message = "공급사 코드를 입력해 주세요.")
        String vendorCode,

        @NotBlank(message = "납품 창고 코드를 입력해 주세요.")
        @Size(max = 32, message = "납품 창고 코드는 32자 이하여야 합니다.")
        String targetWarehouseCode,

        LocalDate expectedArrivalDate,

        @Size(max = 500, message = "메모는 500자 이하여야 합니다.")
        String note,

        @Size(max = 100, message = "품목은 최대 100줄까지 입력할 수 있습니다.")
        List<@NotNull(message = "빈 품목은 입력할 수 없습니다.") @Valid Line> lines
) {
    public record Line(
            @NotBlank(message = "부품 코드를 입력해 주세요.")
            @Size(max = 64, message = "부품 코드는 64자 이하여야 합니다.")
            String sku,

            @JsonDeserialize(using = OrderedQuantityDeserializer.class)
            @NotNull(message = "주문 수량을 입력해 주세요.")
            @Positive(message = "주문 수량은 1 이상이어야 합니다.")
            Integer orderedQuantity
    ) {
    }

    public static final class OrderedQuantityDeserializer extends ValueDeserializer<Integer> {

        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "주문 수량은 정수여야 합니다.");
            }
            return parser.getIntValue();
        }
    }
}
