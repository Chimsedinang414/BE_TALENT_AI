package com.searchjob.auth.adapter.in.web.dto.response;

/** JSON envelope `{ "success": true, "data": ... }` used by admin user endpoints. */
public record ApiResult<T>(boolean success, T data) {
    public static <T> ApiResult<T> ok(T data) {
        return new ApiResult<>(true, data);
    }
}
