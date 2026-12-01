package com.skuad.procurement.dto;

import java.util.List;

public record PageResponse<T>(
        List<T> items,
        long totalCount,
        int totalPages
) {
}
