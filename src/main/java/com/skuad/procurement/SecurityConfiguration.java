package com.skuad.procurement;

import com.skuad.procurement.dto.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.*;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    @Bean
    @Profile("postgres")
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JsonMapper jsonMapper,
            @Qualifier("requestMappingHandlerMapping")
            ObjectProvider<RequestMappingHandlerMapping> handlerMappings
    ) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, exception) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            writeError(response, jsonMapper, HttpStatus.UNAUTHORIZED,
                    "AUTH_ACCESS_TOKEN_INVALID", "인증이 필요합니다. 다시 로그인해 주세요.");
        };

        AuthorizationManager<RequestAuthorizationContext> hqManagementAccess = (authentication, context) ->
                new AuthorizationDecision(hasActiveHqRole(authentication.get(),
                        Set.of("ADMIN", "HQ_MANAGER")));

        AuthorizationManager<RequestAuthorizationContext> hqAccess = (authentication, context) ->
                new AuthorizationDecision(hasActiveHqRole(authentication.get(),
                        Set.of("ADMIN", "HQ_MANAGER", "HQ_STAFF")));
        var createPurchaseOrder = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/purchase-orders");
        var updatePurchaseOrder =
                PathPatternRequestMatcher.pathPattern(HttpMethod.PATCH, "/api/purchase-orders/{poNumber}");
        var confirmPurchaseOrder =
                PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/purchase-orders/{poNumber}/confirm");
        var receivePurchaseOrder =
                PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/purchase-orders/{poNumber}/receive");
        var cancelPurchaseOrder =
                PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/purchase-orders/{poNumber}/cancel");
        var purchaseOrderGroup = PathPatternRequestMatcher.pathPattern("/api/purchase-orders/**");
        String dashboardPath = "/api/procurement/dashboard";
        var dashboardRoute = PathPatternRequestMatcher.pathPattern(dashboardPath);
        RequestMatcher unsupportedProcurementMethod = request ->
                (purchaseOrderGroup.matches(request) || dashboardRoute.matches(request))
                        && isUnsupportedMethod(request, handlerMappings);

        return http
                .csrf(csrf -> csrf.ignoringRequestMatchers(
                        "/api/vendors",
                        "/api/vendors/{vendorCode}",
                        "/api/vendors/{vendorCode}/activation"
                ).ignoringRequestMatchers(
                        createPurchaseOrder,
                        updatePurchaseOrder,
                        confirmPurchaseOrder,
                        receivePurchaseOrder,
                        cancelPurchaseOrder,
                        unsupportedProcurementMethod))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/vendors").access(hqManagementAccess)
                        .requestMatchers(HttpMethod.GET, "/api/vendors/active-options").access(hqAccess)
                        .requestMatchers(HttpMethod.GET, "/api/vendors/{vendorCode}").access(hqManagementAccess)
                        .requestMatchers(HttpMethod.GET, "/api/vendors").access(hqManagementAccess)
                        .requestMatchers(HttpMethod.PATCH, "/api/vendors/{vendorCode}").access(hqManagementAccess)
                        .requestMatchers(HttpMethod.PATCH, "/api/vendors/{vendorCode}/activation")
                        .access(hqManagementAccess)
                        .requestMatchers(
                                createPurchaseOrder, updatePurchaseOrder, confirmPurchaseOrder, receivePurchaseOrder)
                        .access(hqAccess)
                        .requestMatchers(cancelPurchaseOrder).access(hqManagementAccess)
                        .requestMatchers(HttpMethod.GET, "/api/purchase-orders").access(hqAccess)
                        .requestMatchers(HttpMethod.GET, "/api/purchase-orders/summary").access(hqAccess)
                        .requestMatchers(HttpMethod.GET, "/api/purchase-orders/{poNumber}").access(hqAccess)
                        .requestMatchers(HttpMethod.GET, dashboardPath).access(hqAccess)
                        .requestMatchers(unsupportedProcurementMethod).access(hqAccess)
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler((request, response, exception) ->
                                writeAccessDenied(response, jsonMapper)))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(unauthorized)
                        .jwt(Customizer.withDefaults()))
                .build();
    }

    private static boolean isUnsupportedMethod(
            HttpServletRequest request,
            ObjectProvider<RequestMappingHandlerMapping> handlerMappings
    ) {
        try {
            handlerMappings.getObject().getHandler(request);
            return false;
        } catch (HttpRequestMethodNotSupportedException exception) {
            return true;
        } catch (Exception exception) {
            // Allow the fallback only when MVC confirms that no controller handles the method.
            return false;
        }
    }

    @Bean
    @Profile("postgres")
    OAuth2TokenValidator<Jwt> userAccessTokenValidator() {
        // sid는 사용자 로그인 세션의 식별자다. 내부 서비스 토큰에는 이 값이 없다.
        return new DelegatingOAuth2TokenValidator<>(
                new JwtClaimValidator<Object>("sid", sid -> sid != null && !sid.toString().isBlank()),
                new JwtClaimValidator<Instant>("exp", exp -> exp != null && exp.isAfter(Instant.now()))
        );
    }

    @Bean
    @Profile("!postgres")
    SecurityFilterChain localSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .anyRequest().denyAll())
                .build();
    }

    private boolean hasActiveHqRole(Authentication authentication, Set<String> allowedRoles) {
        if (!(authentication instanceof JwtAuthenticationToken user)) {
            return false;
        }

        Jwt token = user.getToken();
        String role = token.getClaimAsString("role");

        return "ACTIVE".equals(token.getClaimAsString("status"))
                && "HQ".equals(token.getClaimAsString("tenancy_type"))
                && "HQ".equals(token.getClaimAsString("tenancy_code"))
                && role != null
                && allowedRoles.contains(role);
    }

    private void writeAccessDenied(HttpServletResponse response, JsonMapper jsonMapper)
            throws IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication instanceof JwtAuthenticationToken user
                && "PENDING".equals(user.getToken().getClaimAsString("status"))) {
            writeError(response, jsonMapper, HttpStatus.FORBIDDEN,
                    "AUTH_PASSWORD_CHANGE_REQUIRED", "비밀번호를 변경한 후 이용해 주세요.");
            return;
        }

        writeError(response, jsonMapper, HttpStatus.FORBIDDEN,
                "AUTH_ACCESS_DENIED", "접근 권한이 없습니다.");
    }

    private void writeError(HttpServletResponse response, JsonMapper jsonMapper,
                            HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getWriter(), ApiResponse.failure(code, message, null));
    }
}
