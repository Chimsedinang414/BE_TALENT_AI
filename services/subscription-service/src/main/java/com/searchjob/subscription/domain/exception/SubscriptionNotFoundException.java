package com.searchjob.subscription.domain.exception;

public class SubscriptionNotFoundException extends RuntimeException {

    private final String errorCode;

    public SubscriptionNotFoundException(String message) {
        super(message);
        this.errorCode = "SUBSCRIPTION_NOT_FOUND";
    }

    public SubscriptionNotFoundException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}

