package com.skuad.procurement.client.inventory;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InventoryWarehouseResponse(
        String code,
        String type,
        Boolean active
) {
}
