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

public record PurchaseOrderReceiveRequest(
        @NotNull(message = "실제 입고일을 입력해 주세요.")
        LocalDate receivedDate,

        @NotEmpty(message = "입고 품목을 입력해 주세요.")
        @Size(max = 100, message = "입고 품목은 최대 100줄까지 입력할 수 있습니다.")
        List<@NotNull(message = "빈 품목은 입력할 수 없습니다.") @Valid Line> lines
) {
    public record Line(
            @JsonDeserialize(using = ReceiptIntegerDeserializer.class)
            @NotNull(message = "품목 줄 번호를 입력해 주세요.")
            @Positive(message = "품목 줄 번호는 1 이상이어야 합니다.")
            Integer lineNo,

            @JsonDeserialize(using = ReceiptIntegerDeserializer.class)
            @NotNull(message = "실입고 수량을 입력해 주세요.")
            @Positive(message = "실입고 수량은 1 이상이어야 합니다.")
            Integer receivedQuantity
    ) {
    }

    public static final class ReceiptIntegerDeserializer extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(
                        Integer.class, "품목 줄 번호와 실입고 수량은 정수여야 합니다.");
            }
            return parser.getIntValue();
        }
    }
}