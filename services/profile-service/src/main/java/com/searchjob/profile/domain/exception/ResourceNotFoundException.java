package com.searchjob.profile.domain.exception;

/**
 * Raised when a requested profile, credential, or resume resource does not exist or is not owned by the actor.
 */
public class ResourceNotFoundException extends ProfileDomainException {

    public ResourceNotFoundException(String message) {
        super("PROFILE_NOT_FOUND", message);
    }
}
