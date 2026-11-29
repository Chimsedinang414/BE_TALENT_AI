package com.searchjob.application.usecase.boundary;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import com.searchjob.application.usecase.model.UseCaseResults.PageData;
import java.util.UUID;

/** Input boundary for the recruiterList workflow. */
public interface ListRecruiterApplications {
    record Input(UUID jobId, String bearer, ApplicationStatus status, int page, int size) {}
    <R> R execute(Input input, OutputBoundary<PageData<ApplicationData>, R> output);
}
