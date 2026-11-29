package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.model.ApplicationReadModel;
import com.searchjob.application.usecase.gateway.ApplicationQueries;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.model.Actor;
import java.util.UUID;

/** Shared access policy for detail, history and resume download workflows. */
public final class ApplicationAccessPolicy {
    private final ApplicationQueries applications;
    private final ProfileGateway profiles;
    public ApplicationAccessPolicy(ApplicationQueries applications, ProfileGateway profiles) {
        this.applications = applications; this.profiles = profiles;
    }
    ApplicationReadModel readable(UUID id, Actor auth, String bearer) {
        var app = applications.findById(id).orElseThrow(ApplicationException::notFound);
        UUID user = auth.userId();
        boolean candidate = auth.candidate();
        if (candidate && app.data().applicantId().equals(user)) return app;
        boolean recruiter = auth.recruiter();
        if (recruiter && app.data().companyId().equals(profiles.ownCompany(bearer))) return app;
        throw ApplicationException.notFound();
    
    }
}
