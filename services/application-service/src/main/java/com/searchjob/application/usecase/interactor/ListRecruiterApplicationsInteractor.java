package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.boundary.ListRecruiterApplications;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.gateway.ApplicationStore;
import com.searchjob.application.usecase.gateway.JobGateway;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import com.searchjob.application.usecase.model.UseCaseResults.PageData;
import java.util.UUID;

public final class ListRecruiterApplicationsInteractor implements ListRecruiterApplications {
    private final ApplicationStore applications;
    private final ProfileGateway profiles;
    private final JobGateway jobs;

    public ListRecruiterApplicationsInteractor(ApplicationStore applications, ProfileGateway profiles, JobGateway jobs) {
        this.applications = applications;
        this.profiles = profiles;
        this.jobs = jobs;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<PageData<ApplicationData>, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private PageData<ApplicationData> handle(Input input) {
        var jobId = input.jobId();
        var bearer = input.bearer();
        var status = input.status();
        var page = input.page();
        var size = input.size();

        UUID company = profiles.ownCompany(bearer);
        if (applications.existsByJobId(jobId)) {
            if (!applications.existsByJobIdAndCompanyId(jobId, company)) throw new ApplicationException(ApplicationException.Kind.NOT_FOUND, "JOB_NOT_FOUND", "Job not found");
        } else {
            if (!jobs.status(jobId).companyId().equals(company.toString())) throw new ApplicationException(ApplicationException.Kind.NOT_FOUND, "JOB_NOT_FOUND", "Job not found");
        }
        return applications.list(null, jobId, company, status, page, size).map(ApplicationData::from);
    }
}
