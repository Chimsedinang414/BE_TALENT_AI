package com.searchjob.auth.domain.exception;

/** Transport-agnostic status category mapped to HTTP status codes by web adapters. */
public enum AuthDomainStatus {
    BAD_REQUEST(400),
    UNAUTHORIZED(401),
    FORBIDDEN(403),
    NOT_FOUND(404),
    CONFLICT(409),
    SERVICE_UNAVAILABLE(503),
    INTERNAL_SERVER_ERROR(500);

    private final int code;

    AuthDomainStatus(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public boolean isServerError() {
        return code >= 500;
    }
}
