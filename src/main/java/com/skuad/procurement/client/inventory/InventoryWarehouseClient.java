package com.skuad.procurement.client.inventory;

import com.skuad.procurement.client.ServiceAuthenticatedClient;
import com.skuad.procurement.dto.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.Locale;
import java.util.Optional;

@Component
@Profile("service-auth")
public class InventoryWarehouseClient {

    private static final ParameterizedTypeReference<ApiResponse<InventoryWarehouseResponse>>
            WAREHOUSE_RESPONSE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Void>>
            ERROR_RESPONSE = new ParameterizedTypeReference<>() {};

    private final ServiceAuthenticatedClient serviceClient;

    public InventoryWarehouseClient(
            ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService authorizedClients,
            @Value("${INVENTORY_BASE_URL}") String inventoryBaseUrl
    ) {
        this.serviceClient = new ServiceAuthenticatedClient(
                registrations, authorizedClients, "inventory", inventoryBaseUrl);
    }

    public Optional<InventoryWarehouseResponse> findByCode(String warehouseCode) {
        String code = warehouseCode.strip().toUpperCase(Locale.ROOT);
        try {
            return serviceClient.exchange(
                    client -> client.get().uri("/internal/inventory/warehouses/{warehouseCode}", code),
                    (request, response) -> readWarehouse(response, code));
        } catch (OAuth2AuthorizationException | RestClientException | IllegalArgumentException e) {
            throw new WarehouseLookupUnavailableException("Inventory 창고 조회에 실패했습니다.", e);
        }
    }

    private Optional<InventoryWarehouseResponse> readWarehouse(
            ConvertibleClientHttpResponse response, String code
    ) throws IOException {
        int status = response.getStatusCode().value();
        if (status == 404) {
            ApiResponse<Void> error = response.bodyTo(ERROR_RESPONSE);
            if (error != null && !error.success() && error.error() != null
                    && "WAREHOUSE_NOT_FOUND".equals(error.error().code())) {
                return Optional.empty();
            }
        }
        if (status != 200) {
            throw new WarehouseLookupUnavailableException("Inventory 창고 조회 응답 상태: " + status);
        }

        ApiResponse<InventoryWarehouseResponse> result = response.bodyTo(WAREHOUSE_RESPONSE);
        InventoryWarehouseResponse warehouse = result == null ? null : result.data();
        if (result == null || !result.success() || warehouse == null
                || !code.equals(warehouse.code()) || warehouse.active() == null
                || (!"HQ".equals(warehouse.type()) && !"BRANCH".equals(warehouse.type()))) {
            throw new WarehouseLookupUnavailableException("Inventory 창고 응답이 올바르지 않습니다.");
        }
        return Optional.of(warehouse);
    }

    public static class WarehouseLookupUnavailableException extends RuntimeException {

        public WarehouseLookupUnavailableException(String message) {
            super(message);
        }

        public WarehouseLookupUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
