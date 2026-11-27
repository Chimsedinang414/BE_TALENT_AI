package com.searchjob.jobpostingservice.application.exception;

public class JobException extends RuntimeException {
    public enum FailureType { INVALID_INPUT, NOT_FOUND, CONFLICT, FORBIDDEN, UNAUTHENTICATED, UNAVAILABLE, PRECONDITION }
    private final FailureType type;
    private final String code;
    private final String field;
    public JobException(FailureType type, String code, String message) {
        this(type, code, message, null);
    }
    public JobException(FailureType type, String code, String message, String field) {
        super(message);
        this.type = type;
        this.code = code;
        this.field = field;
    }
    public FailureType getType() { return type; }
    public String getCode() { return code; }
    public String getField() { return field; }
}
