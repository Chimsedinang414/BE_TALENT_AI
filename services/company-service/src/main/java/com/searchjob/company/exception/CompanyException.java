package com.searchjob.company.exception;

import org.springframework.http.HttpStatus;

public class CompanyException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public CompanyException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }

    public static CompanyException notFound(String code, String message) {
        return new CompanyException(HttpStatus.NOT_FOUND, code, message);
    }
}
