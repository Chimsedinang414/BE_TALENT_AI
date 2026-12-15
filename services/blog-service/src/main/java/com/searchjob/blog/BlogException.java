package com.searchjob.blog;

import org.springframework.http.HttpStatus;

final class BlogException extends RuntimeException {
    final HttpStatus status;
    final String code;

    BlogException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    static BlogException invalid(String message) {
        return new BlogException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }

    static BlogException notFound(String message) {
        return new BlogException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    static BlogException conflict(String code, String message) {
        return new BlogException(HttpStatus.CONFLICT, code, message);
    }
}
