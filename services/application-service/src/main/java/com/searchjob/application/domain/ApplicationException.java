package com.searchjob.application.domain;

public class ApplicationException extends RuntimeException {
    public enum Kind { INVALID_INPUT, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, CONFLICT, UNAVAILABLE }
    private final Kind kind;
    private final String code;
    public ApplicationException(Kind kind, String code, String message) {
        super(message); this.kind = kind; this.code = code;
    }
    public Kind kind() { return kind; }
    public String code() { return code; }
    public static ApplicationException unavailable(String dependency) {
        return new ApplicationException(Kind.UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", dependency + " is unavailable");
    }
    public static ApplicationException notFound() {
        return new ApplicationException(Kind.NOT_FOUND, "APPLICATION_NOT_FOUND", "Application not found");
    }
}
