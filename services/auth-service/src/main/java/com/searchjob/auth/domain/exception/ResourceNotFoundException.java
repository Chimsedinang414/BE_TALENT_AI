package com.searchjob.auth.domain.exception;

public class ResourceNotFoundException extends AuthException {

    public ResourceNotFoundException(String message) {
        super("RESOURCE_NOT_FOUND", message, AuthDomainStatus.NOT_FOUND);
    }

    public ResourceNotFoundException() {
        this("Requested resource not found");
    }
}
