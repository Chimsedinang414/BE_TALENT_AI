package com.searchjob.notification.domain.model;

public enum NotificationStatus {
    PENDING("pending"),
    SENT("sent"),
    FAILED("failed"),
    READ("read");

    private final String code;

    NotificationStatus(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
