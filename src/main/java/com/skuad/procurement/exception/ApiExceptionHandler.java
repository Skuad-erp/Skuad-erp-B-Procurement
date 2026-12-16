package com.skuad.procurement.exception;

import com.skuad.procurement.client.inventory.InventoryStockChangeClient.StockChangeRejectedException;
import com.skuad.procurement.client.inventory.InventoryStockChangeClient.StockChangeUnavailableException;
import com.skuad.procurement.client.inventory.InventoryWarehouseClient.WarehouseLookupUnavailableException;
import com.skuad.procurement.client.item.ItemLookupClient.ItemLookupUnavailableException;
import com.skuad.procurement.dto.ApiResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class ApiExceptionHandler {

    @ExceptionHandler(DuplicateVendorCodeException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicateVendorCode(
            DuplicateVendorCodeException exception
    ) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.failure(
                        "VENDOR_CODE_DUPLICATE", exception.getMessage(), null));
    }

    @ExceptionHandler(VendorNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleVendorNotFound(
            VendorNotFoundException exception
    ) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.failure(
                        "VENDOR_NOT_FOUND", exception.getMessage(), null));
    }

    @ExceptionHandler(PurchaseOrderNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handlePurchaseOrderNotFound(
            PurchaseOrderNotFoundException exception
    ) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.failure(
                        "PO_NOT_FOUND", exception.getMessage(), null));
    }

    @ExceptionHandler(PurchaseOrderStatusConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handlePurchaseOrderStatusConflict(
            PurchaseOrderStatusConflictException exception
    ) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.failure("PO_STATUS_CONFLICT", exception.getMessage(), null));
    }

    @ExceptionHandler(PurchaseOrderVersionConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handlePurchaseOrderVersionConflict(
            PurchaseOrderVersionConflictException exception
    ) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.failure("PO_VERSION_CONFLICT", exception.getMessage(), null));
    }

    @ExceptionHandler(InvalidPurchaseOrderDateRangeException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidPurchaseOrderDateRange(
            InvalidPurchaseOrderDateRangeException exception
    ) {
        return validationError(Map.of(exception.getField(), exception.getMessage()));
    }

    @ExceptionHandler(InvalidPurchaseOrderInputException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidPurchaseOrderInput(
            InvalidPurchaseOrderInputException exception
    ) {
        return validationError(Map.of(exception.getField(), exception.getMessage()));
    }

    @ExceptionHandler(WarehouseLookupUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleWarehouseLookupUnavailable() {
        return dependencyUnavailable("inventory", "납품 창고 정보를 확인할 수 없습니다.");
    }

    @ExceptionHandler(StockChangeRejectedException.class)
    public ResponseEntity<ApiResponse<Void>> handleStockChangeRejected(StockChangeRejectedException exception) {
        ApiResponse.ErrorBody error = exception.getError();
        return ResponseEntity.status(exception.getHttpStatus())
                .body(ApiResponse.failure(error.code(), error.message(), error.details()));
    }

    @ExceptionHandler(StockChangeUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleStockChangeUnavailable() {
        return dependencyUnavailable("inventory", "입고 재고 반영 결과를 확인할 수 없습니다.");
    }

    @ExceptionHandler(ItemLookupUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleItemLookupUnavailable() {
        return dependencyUnavailable("item", "부품 정보를 확인할 수 없습니다.");
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiResponse<Void>> handleDatabaseFailure(DataAccessException exception) {
        log.error("구매 서비스 데이터베이스 작업에 실패했습니다. 예외 유형={}", exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure("INTERNAL_SERVER_ERROR", "요청을 처리하지 못했습니다.", null));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidRequestFormat() {
        return ResponseEntity.badRequest()
                .body(ApiResponse.failure("REQUEST_INVALID_FORMAT", "요청 형식이 올바르지 않습니다.", null));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .headers(exception.getHeaders())
                .body(ApiResponse.failure("REQUEST_METHOD_NOT_ALLOWED", "지원하지 않는 요청 메서드입니다.", null));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(
            MethodArgumentNotValidException exception
    ) {
        Map<String, String> details = new LinkedHashMap<>();

        for (FieldError error : exception.getBindingResult().getFieldErrors()) {
            String message = error.isBindingFailure()
                    ? "입력값의 형식이 올바르지 않습니다."
                    : error.getDefaultMessage();
            details.putIfAbsent(error.getField(), message);
        }

        return validationError(details);
    }

    private ResponseEntity<ApiResponse<Void>> validationError(Map<String, String> details) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.failure(
                        "VALIDATION_ERROR", "요청 값이 올바르지 않습니다.", details));
    }

    private ResponseEntity<ApiResponse<Void>> dependencyUnavailable(String service, String message) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.failure("PO_DEPENDENCY_UNAVAILABLE", message, Map.of("service", service)));
    }
}
