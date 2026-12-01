package com.searchjob.jobpostingservice.presentation.rest.dto.response;

public record ApiResponse<T>(int code, String message, T data) {
    public static <T> ApiResponse<T> success(T data) { return new ApiResponse<>(200, "Success", data); }
}
