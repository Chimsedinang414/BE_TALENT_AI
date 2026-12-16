package com.searchjob.blog.exception;

public final class BlogException extends RuntimeException {
    public enum Kind { INVALID, NOT_FOUND, CONFLICT, UPSTREAM_FAILURE }

    private final Kind kind;
    private final String code;

    private BlogException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return code;
    }

    public static BlogException invalid(String message) {
        return new BlogException(Kind.INVALID, "VALIDATION_FAILED", message);
    }

    public static BlogException invalidImage() {
        return invalid("Upload a valid JPEG, PNG, or WebP image.");
    }

    public static BlogException notFound(String message) {
        return new BlogException(Kind.NOT_FOUND, "NOT_FOUND", message);
    }

    public static BlogException conflict(String code, String message) {
        return new BlogException(Kind.CONFLICT, code, message);
    }

    public static BlogException upstreamFailure(String code, String message) {
        return new BlogException(Kind.UPSTREAM_FAILURE, code, message);
    }
}
