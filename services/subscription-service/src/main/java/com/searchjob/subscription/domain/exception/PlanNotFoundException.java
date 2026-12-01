package com.searchjob.subscription.domain.exception;

public class PlanNotFoundException extends RuntimeException {

    private final String errorCode;

    public PlanNotFoundException(String message) {
        super(message);
        this.errorCode = "PLAN_NOT_FOUND";
    }

    public PlanNotFoundException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}

