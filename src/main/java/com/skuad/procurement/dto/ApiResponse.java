package com.skuad.procurement.dto;

// T는 응답의 data에 들어가는 값의 타입이다.
public record ApiResponse<T>(boolean success, T data, ErrorBody error) {

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(true, data, null);
    }

    public static ApiResponse<Void> failure(String code, String message, Object details) {
        return new ApiResponse<>(false, null, new ErrorBody(code, message, details));
    }

    public record ErrorBody(String code, String message, Object details) {
    }
}