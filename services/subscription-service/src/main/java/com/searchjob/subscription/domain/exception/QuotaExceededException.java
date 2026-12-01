package com.searchjob.subscription.domain.exception;

public class QuotaExceededException extends RuntimeException {

    private final String errorCode;
    private final String featureKey;
    private final int limit;
    private final int currentUsage;

    public QuotaExceededException(String message, String featureKey, int limit, int currentUsage) {
        super(message);
        this.errorCode = "QUOTA_EXCEEDED";
        this.featureKey = featureKey;
        this.limit = limit;
        this.currentUsage = currentUsage;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getFeatureKey() {
        return featureKey;
    }

    public int getLimit() {
        return limit;
    }

    public int getCurrentUsage() {
        return currentUsage;
    }
}

