package com.searchjob.chat.domain.model;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Supported message payload types (kept extensible for future attachments).
 */
public enum MessageType {
    TEXT("text"),
    SYSTEM("system");

    private final String wireValue;

    MessageType(String wireValue) {
        this.wireValue = wireValue;
    }

    @JsonValue
    public String wireValue() {
        return wireValue;
    }

    public static MessageType fromWireValue(String value) {
        if ("system".equalsIgnoreCase(value)) {
            return SYSTEM;
        }
        return TEXT;
    }
}
