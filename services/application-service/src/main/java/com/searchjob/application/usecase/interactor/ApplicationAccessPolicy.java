package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.usecase.gateway.ApplicationStore;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.model.Actor;
import java.util.UUID;

/** Shared access policy for detail, history and resume download workflows. */
public final class ApplicationAccessPolicy {
    private final ApplicationStore applications;
    private final ProfileGateway profiles;
    public ApplicationAccessPolicy(ApplicationStore applications, ProfileGateway profiles) {
        this.applications = applications; this.profiles = profiles;
    }
    JobApplication readable(UUID id, Actor auth, String bearer) {
        var app = applications.findById(id).orElseThrow(ApplicationException::notFound);
        UUID user = auth.userId();
        boolean candidate = auth.candidate();
        if (candidate && app.getApplicantId().equals(user)) return app;
        boolean recruiter = auth.recruiter();
        if (recruiter && app.getCompanyId().equals(profiles.ownCompany(bearer))) return app;
        throw ApplicationException.notFound();
    
    }
}
