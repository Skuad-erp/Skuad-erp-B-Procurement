package com.skuad.procurement.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.skuad.procurement.dto.PurchaseOrderCreateRequest.Line;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Getter;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

@Getter
public class PurchaseOrderUpdateRequest {

    private String vendorCode;

    @Size(max = 32, message = "납품 창고 코드는 32자 이하여야 합니다.")
    private String targetWarehouseCode;

    private LocalDate expectedArrivalDate;

    @Size(max = 500, message = "메모는 500자 이하여야 합니다.")
    private String note;

    @Size(max = 100, message = "품목은 최대 100줄까지 입력할 수 있습니다.")
    private List<@NotNull(message = "빈 품목은 입력할 수 없습니다.") @Valid Line> lines;

    @Getter(AccessLevel.NONE)
    private final EnumSet<Field> suppliedFields = EnumSet.noneOf(Field.class);

    @JsonSetter("vendorCode")
    public void setVendorCode(String vendorCode) {
        this.vendorCode = vendorCode;
        suppliedFields.add(Field.VENDOR_CODE);
    }

    @JsonSetter("targetWarehouseCode")
    public void setTargetWarehouseCode(String targetWarehouseCode) {
        this.targetWarehouseCode = targetWarehouseCode;
        suppliedFields.add(Field.TARGET_WAREHOUSE_CODE);
    }

    @JsonSetter("expectedArrivalDate")
    public void setExpectedArrivalDate(LocalDate expectedArrivalDate) {
        this.expectedArrivalDate = expectedArrivalDate;
        suppliedFields.add(Field.EXPECTED_ARRIVAL_DATE);
    }

    @JsonSetter("note")
    public void setNote(String note) {
        this.note = note;
        suppliedFields.add(Field.NOTE);
    }

    @JsonSetter("lines")
    public void setLines(List<Line> lines) {
        this.lines = lines;
        suppliedFields.add(Field.LINES);
    }

    public boolean hasField(Field field) {
        return suppliedFields.contains(field);
    }

    public enum Field {
        VENDOR_CODE,
        TARGET_WAREHOUSE_CODE,
        EXPECTED_ARRIVAL_DATE,
        NOTE,
        LINES
    }
}