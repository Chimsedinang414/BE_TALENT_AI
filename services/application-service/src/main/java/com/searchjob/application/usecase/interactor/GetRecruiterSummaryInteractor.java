package com.searchjob.application.usecase.interactor;

import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.model.RecruiterStatistics.Summary;

public final class GetRecruiterSummaryInteractor implements GetRecruiterSummary {
    private final ApplicationQueries applications;
    private final ProfileGateway profiles;

    public GetRecruiterSummaryInteractor(ApplicationQueries applications, ProfileGateway profiles) {
        this.applications = applications; this.profiles = profiles;
    }

    public <R> R execute(Input input, OutputBoundary<Summary, R> output) {
        return output.present(applications.recruiterSummary(profiles.ownCompany(input.bearer())));
    }
}
