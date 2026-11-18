package com.searchjob.notification.entity;

public enum NotificationChannel {
    IN_APP("in_app"),
    EMAIL("email"),
    IN_APP_AND_EMAIL("in_app_and_email");

    private final String code;

    NotificationChannel(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static NotificationChannel fromCode(String code) {
        if (code == null) return IN_APP;
        for (NotificationChannel channel : values()) {
            if (channel.code.equalsIgnoreCase(code) || channel.name().equalsIgnoreCase(code)) {
                return channel;
            }
        }
        return IN_APP;
    }
}

