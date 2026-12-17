package com.searchjob.chat.domain.exception;

/**
 * Standardized business error codes for Chat domain aligned with TalentAI API contract.
 */
public enum ChatErrorCode {
    VALIDATION_FAILED(400, "VALIDATION_FAILED"),
    CONVERSATION_CLOSED(400, "CONVERSATION_CLOSED"),
    APPLICATION_CLOSED(400, "APPLICATION_CLOSED"),
    MESSAGE_TOO_LONG(400, "MESSAGE_TOO_LONG"),
    UNAUTHORIZED(401, "UNAUTHORIZED"),
    CHAT_FORBIDDEN(403, "CHAT_FORBIDDEN"),
    CHAT_BLOCKED(403, "CHAT_BLOCKED"),
    CONVERSATION_NOT_FOUND(404, "CONVERSATION_NOT_FOUND"),
    APPLICATION_NOT_FOUND(404, "APPLICATION_NOT_FOUND"),
    BULK_REQUEST_CONFLICT(409, "BULK_REQUEST_CONFLICT"),
    BULK_REQUEST_IN_PROGRESS(409, "BULK_REQUEST_IN_PROGRESS"),
    INVALID_JOB_ATTACHMENT(400, "INVALID_JOB_ATTACHMENT"),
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
