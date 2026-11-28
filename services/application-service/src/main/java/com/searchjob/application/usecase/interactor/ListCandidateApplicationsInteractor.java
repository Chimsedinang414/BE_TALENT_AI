package com.searchjob.application.usecase.interactor;

import com.searchjob.application.usecase.boundary.ListCandidateApplications;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.gateway.ApplicationStore;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import com.searchjob.application.usecase.model.UseCaseResults.PageData;

public final class ListCandidateApplicationsInteractor implements ListCandidateApplications {
    private final ApplicationStore applications;

    public ListCandidateApplicationsInteractor(ApplicationStore applications) {
        this.applications = applications;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<PageData<ApplicationData>, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private PageData<ApplicationData> handle(Input input) {
        var user = input.user();
        var status = input.status();
        var page = input.page();
        var size = input.size();

        return applications.list(user, null, null, status, page, size).map(ApplicationData::from);
    }
}
