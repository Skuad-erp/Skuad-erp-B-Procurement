package com.skuad.procurement.dto;

import com.skuad.procurement.entity.PurchaseOrderStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.List;

public record PurchaseOrderListRequest(
        @Min(value = 1, message = "페이지 번호는 1이상이어야 합니다.")
        Integer page,

        @Pattern(regexp = "10|20|50", message ="페이지 크기는 10, 20, 50 중 하나여야 합니다.")
        String size,

        String keyword,
        List<@NotNull PurchaseOrderStatus> statuses,
        String vendorCode,
        Boolean delayed,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate startDate,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate endDate,

        @Pattern(regexp = "createdAt|expectedArrivalDate|totalAmount",
                message = "정렬 기준은 등록일, 도착 예정일, 총금액 중 하나여야 합니다.")
        String sort,

        @Pattern(regexp = "asc|desc", message = "정렬 방향은 asc 또는 desc여야 합니다.")
        String direction
) {
    public PurchaseOrderListRequest {
        page = page == null ? 1 : page;
        size = size == null ? "20" : size;
        delayed = Boolean.TRUE.equals(delayed);
        sort = sort == null ? "createdAt" : sort;
        direction = direction == null ? "desc" : direction;
    }
}
