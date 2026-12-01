package com.searchjob.company.domain.exception;

public class CompanyException extends RuntimeException {
    private final FailureType status;
    private final String code;

    public CompanyException(FailureType status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public FailureType getStatus() { return status; }
    public String getCode() { return code; }

    public static CompanyException notFound(String code, String message) {
        return new CompanyException(FailureType.NOT_FOUND, code, message);
    }
}
