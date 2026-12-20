package com.skuad.procurement;

import com.skuad.procurement.controller.PurchaseOrderController;
import com.skuad.procurement.dto.PurchaseOrderCreateRequest;
import com.skuad.procurement.service.PurchaseOrderService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.handler;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PurchaseOrderController.class, properties = {
        "AUTH_ISSUER_URI=https://auth.example.test",
        "AUTH_JWKS_URI=https://auth.example.test/oauth2/jwks"
})
@Import(SecurityConfiguration.class)
@ImportAutoConfiguration({ServletWebSecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class})
@ActiveProfiles("postgres")
class PurchaseOrderSecurityTest {

    private static final String ORDER_NUMBER = "PO-2026-0001";
    private static final String TOKEN = "purchase-order-test-token";
    private static final String TOKEN_SUBJECT = "TEST001";
    private static final String TOKEN_NAME = "검수 담당자";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PurchaseOrderService purchaseOrderService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void takesCreatorIdentityFromAccessToken() throws Exception {
        MockHttpServletRequestBuilder request = post("/api/purchase-orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vendorCode":"VD-001","targetWarehouseCode":"WH-HQ-001"}
                        """);

        mockMvc.perform(authenticatedRequest(request, "HQ_MANAGER", "HQ", "HQ", "ACTIVE"))
                .andExpect(status().isCreated());

        verify(purchaseOrderService).createDraft(any(PurchaseOrderCreateRequest.class),
                eq(TOKEN_SUBJECT), eq(TOKEN_NAME));
    }

    @Test
    void takesConfirmerIdentityFromAccessToken() throws Exception {
        mockMvc.perform(authenticatedPost("confirm", "HQ_MANAGER", "HQ", "HQ", "ACTIVE"))
                .andExpect(status().isOk());

        verify(purchaseOrderService).confirmDraft(ORDER_NUMBER, TOKEN_SUBJECT, TOKEN_NAME);
    }

    @ParameterizedTest(name = "{0}: {1} can proceed")
    @CsvSource({
            "confirm, ADMIN", "confirm, HQ_MANAGER", "confirm, HQ_STAFF",
            "receive, ADMIN", "receive, HQ_MANAGER", "receive, HQ_STAFF",
            "cancel, ADMIN", "cancel, HQ_MANAGER"
    })
    void permitsHqRolesForTheirAllowedOperations(String operation, String role) throws Exception {
        mockMvc.perform(authenticatedPost(operation, role, "HQ", "HQ", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(handler().handlerType(PurchaseOrderController.class))
                .andExpect(jsonPath("$.success").value(true));
    }

    @ParameterizedTest(name = "{0}: {1} is forbidden")
    @CsvSource({
            "confirm, BRANCH_MANAGER", "confirm, BRANCH_STAFF",
            "receive, BRANCH_MANAGER", "receive, BRANCH_STAFF",
            "cancel, BRANCH_MANAGER", "cancel, BRANCH_STAFF"
    })
    void rejectsBranchRolesForAllPurchaseOrderChanges(String operation, String role) throws Exception {
        mockMvc.perform(authenticatedPost(operation, role, "BRANCH", "WH-BR-001", "ACTIVE"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));

        verifyNoInteractions(purchaseOrderService);
    }

    @Test
    void rejectsCancellationByHqStaff() throws Exception {
        mockMvc.perform(authenticatedPost("cancel", "HQ_STAFF", "HQ", "HQ", "ACTIVE"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));

        verifyNoInteractions(purchaseOrderService);
    }

    @Test
    void rejectsPendingHqAccountBeforeChangingAnOrder() throws Exception {
        mockMvc.perform(authenticatedPost("confirm", "HQ_MANAGER", "HQ", "HQ", "PENDING"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_PASSWORD_CHANGE_REQUIRED"));

        verifyNoInteractions(purchaseOrderService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"confirm", "receive", "cancel"})
    void requiresAuthenticationForEveryPurchaseOrderChange(String operation) throws Exception {
        mockMvc.perform(orderPost(operation))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_TOKEN_INVALID"));

        verifyNoInteractions(purchaseOrderService);
    }

    private MockHttpServletRequestBuilder authenticatedPost(
            String operation, String role, String tenancyType, String tenancyCode, String accountStatus
    ) {
        return authenticatedRequest(orderPost(operation), role, tenancyType, tenancyCode, accountStatus);
    }

    private MockHttpServletRequestBuilder authenticatedRequest(
            MockHttpServletRequestBuilder request, String role, String tenancyType, String tenancyCode,
            String accountStatus
    ) {
        Jwt jwt = Jwt.withTokenValue(TOKEN)
                .header("alg", "RS256")
                .subject(TOKEN_SUBJECT)
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("sid", "purchase-order-test-session")
                .claim("name", TOKEN_NAME)
                .claim("role", role)
                .claim("tenancy_type", tenancyType)
                .claim("tenancy_code", tenancyCode)
                .claim("status", accountStatus)
                .build();
        when(jwtDecoder.decode(TOKEN)).thenReturn(jwt);

        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
    }

    private MockHttpServletRequestBuilder orderPost(String operation) {
        MockHttpServletRequestBuilder request = post("/api/purchase-orders/{poNumber}/{operation}",
                ORDER_NUMBER, operation);
        if ("receive".equals(operation)) {
            request.contentType(MediaType.APPLICATION_JSON).content("""
                    {"receivedDate":"2026-12-16","lines":[{"lineNo":1,"receivedQuantity":2}]}
                    """);
        }
        return request;
    }
}
