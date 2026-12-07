package com.skuad.procurement.exception;

import com.skuad.procurement.dto.ApiResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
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

    @ExceptionHandler(InvalidPurchaseOrderDateRangeException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidPurchaseOrderDateRange(
            InvalidPurchaseOrderDateRangeException exception
    ) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.failure(
                        "VALIDATION_ERROR",
                        "요청 값이 올바르지 않습니다.",
                        Map.of(exception.getField(), exception.getMessage())));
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

        return ResponseEntity.badRequest()
                .body(ApiResponse.failure(
                        "VALIDATION_ERROR", "요청 값이 올바르지 않습니다.", details));
    }
}
