package com.searchjob.notification.domain.model;

public enum NotificationChannel {
    EMAIL("email"),
    IN_APP("in_app"),
    IN_APP_AND_EMAIL("in_app_and_email"),
    PUSH("push");

    private final String code;

    NotificationChannel(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static NotificationChannel fromCode(String code) {
        for (NotificationChannel c : values()) {
            if (c.code.equalsIgnoreCase(code)) {
                return c;
            }
        }
        return IN_APP;
    }
}
