package com.searchjob.profile.domain.exception;

public class IncompleteProfileException extends ProfileDomainException {
    public IncompleteProfileException() {
        super("PROFILE_INCOMPLETE", "Complete your name and email before applying");
    }
}
