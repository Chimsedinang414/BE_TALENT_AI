package com.searchjob.chat.domain.exception;

/**
 * Standardized business error codes for Chat domain aligned with TalentAI API contract.
 */
public enum ChatErrorCode {
    VALIDATION_FAILED(400, "VALIDATION_FAILED"),
    CONVERSATION_CLOSED(400, "CONVERSATION_CLOSED"),
    APPLICATION_CLOSED(400, "APPLICATION_CLOSED"),
    MESSAGE_TOO_LONG(400, "MESSAGE_TOO_LONG"),
    MESSAGE_EDIT_WINDOW_EXPIRED(400, "MESSAGE_EDIT_WINDOW_EXPIRED"),
    MESSAGE_NOT_MODIFIABLE(400, "MESSAGE_NOT_MODIFIABLE"),
    UNAUTHORIZED(401, "UNAUTHORIZED"),
    CHAT_FORBIDDEN(403, "CHAT_FORBIDDEN"),
    CHAT_BLOCKED(403, "CHAT_BLOCKED"),
    CONVERSATION_NOT_FOUND(404, "CONVERSATION_NOT_FOUND"),
    MESSAGE_NOT_FOUND(404, "MESSAGE_NOT_FOUND"),
    APPLICATION_NOT_FOUND(404, "APPLICATION_NOT_FOUND"),
    REPORT_ALREADY_EXISTS(409, "REPORT_ALREADY_EXISTS"),
    CHAT_AWAITING_CANDIDATE_REPLY(429, "CHAT_AWAITING_CANDIDATE_REPLY"),
    CHAT_RATE_LIMITED(429, "CHAT_RATE_LIMITED"),
    UPSTREAM_UNAVAILABLE(503, "UPSTREAM_UNAVAILABLE");

    private final int httpStatus;
    private final String code;

    ChatErrorCode(int httpStatus, String code) {
        this.httpStatus = httpStatus;
        this.code = code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String code() {
        return code;
    }
}
