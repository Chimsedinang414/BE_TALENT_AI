package com.searchjob.chat.domain.exception;

/**
 * Domain-level exception carrying a standardized {@link ChatErrorCode}.
 */
public class ChatDomainException extends RuntimeException {

    private final ChatErrorCode errorCode;

    public ChatDomainException(ChatErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ChatDomainException(ChatErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public ChatErrorCode errorCode() {
        return errorCode;
    }
}
