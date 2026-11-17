package com.aicm.shared.api;

public record ApiResponse<T>(T data, String traceId) {

    public static <T> ApiResponse<T> success(T data, String traceId) {
        return new ApiResponse<>(data, traceId);
    }
}

