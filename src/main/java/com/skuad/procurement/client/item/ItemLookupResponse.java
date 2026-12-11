package com.skuad.procurement.client.item;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ItemLookupResponse(
        List<LookupItem> items,
        List<String> missingSkus
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LookupItem(
            String sku,
            String name,
            String unit,
            Integer unitPrice,
            Boolean active
    ) {

    }
}
