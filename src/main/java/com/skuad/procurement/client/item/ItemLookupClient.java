package com.skuad.procurement.client.item;

import com.skuad.procurement.client.ServiceAuthenticatedClient;
import com.skuad.procurement.dto.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
@Profile("service-auth")
public class ItemLookupClient {

    private static final ParameterizedTypeReference<ApiResponse<ItemLookupResponse>> LOOKUP_RESPONSE =
            new ParameterizedTypeReference<>() {};

    private final String itemBaseUrl;
    private final ServiceAuthenticatedClient serviceClient;

    public ItemLookupClient(
            ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService authorizedClients,
            @Value("${ITEM_BASE_URL:}") String itemBaseUrl
    ) {
        this.itemBaseUrl = itemBaseUrl;
        this.serviceClient = new ServiceAuthenticatedClient(registrations, authorizedClients, "item", itemBaseUrl);
    }

    public ItemLookupResponse lookup(List<String> skus) {
        if (skus.isEmpty()) {
            return new ItemLookupResponse(List.of(), List.of());
        }
        if (itemBaseUrl.isBlank()) {
            throw new ItemLookupUnavailableException("Item 서비스 주소가 설정되지 않았습니다.");
        }

        try {
            var body = Map.of("skus", new ArrayList<>(skus));
            return serviceClient.exchange(
                    client -> client.post()
                            .uri("/internal/items/lookup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body),
                    (request, response) -> readLookup(response));
        } catch (OAuth2AuthorizationException | RestClientException | IllegalArgumentException e) {
            throw new ItemLookupUnavailableException("Item 부품 조회에 실패했습니다.", e);
        }
    }

    private ItemLookupResponse readLookup(ConvertibleClientHttpResponse response) throws IOException {
        if (!HttpStatus.OK.equals(response.getStatusCode())) {
            throw new ItemLookupUnavailableException("Item 부품 조회 응답 상태: " + response.getStatusCode().value());
        }
        ApiResponse<ItemLookupResponse> result = response.bodyTo(LOOKUP_RESPONSE);
        ItemLookupResponse data = result == null ? null : result.data();
        if (result == null || !result.success() || data == null
                || data.items() == null || data.missingSkus() == null) {
            throw new ItemLookupUnavailableException("Item 부품 조회 응답이 올바르지 않습니다.");
        }
        return data;
    }

    public static class ItemLookupUnavailableException extends RuntimeException {

        public ItemLookupUnavailableException(String message) {
            super(message);
        }

        public ItemLookupUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
