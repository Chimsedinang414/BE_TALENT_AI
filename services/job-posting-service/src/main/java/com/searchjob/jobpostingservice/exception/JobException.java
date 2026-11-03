package com.searchjob.jobpostingservice.exception;

import org.springframework.http.HttpStatus;

public class JobException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final String field;
    public JobException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }
    public JobException(HttpStatus status, String code, String message, String field) {
        super(message);
        this.status = status;
        this.code = code;
        this.field = field;
    }
    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }
    public String getField() { return field; }
}
