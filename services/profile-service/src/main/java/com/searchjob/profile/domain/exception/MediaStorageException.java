package com.searchjob.profile.domain.exception;

/**
 * Raised when an outbound cloud storage operation fails or returns an incomplete response.
 */
public class MediaStorageException extends ProfileDomainException {

    private final boolean badGateway;

    public MediaStorageException(String message, boolean badGateway) {
        super("INTERNAL_SERVER_ERROR", message);
        this.badGateway = badGateway;
    }

    public MediaStorageException(String message, boolean badGateway, Throwable cause) {
        super("INTERNAL_SERVER_ERROR", message, cause);
        this.badGateway = badGateway;
    }

    public boolean isBadGateway() {
        return badGateway;
    }
}
