package com.searchjob.profile.domain.exception;

public class ResumeNotFoundException extends ProfileDomainException {
    public ResumeNotFoundException() { super("CV_NOT_FOUND", "CV not found or not owned by you"); }
}
