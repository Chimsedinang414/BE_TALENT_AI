package com.searchjob.profile.domain.exception;

/**
 * Raised when cloud media storage is not configured in the current environment.
 */
public class MediaStorageUnavailableException extends ProfileDomainException {

    public MediaStorageUnavailableException(String message) {
        super("SERVICE_UNAVAILABLE", message);
    }
}
