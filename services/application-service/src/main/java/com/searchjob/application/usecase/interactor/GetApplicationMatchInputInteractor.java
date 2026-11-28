package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.boundary.GetApplicationMatchInput;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.gateway.ApplicationStore;
import com.searchjob.application.usecase.gateway.ResumeSnapshotGateway;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import com.searchjob.application.usecase.model.UseCaseResults.MatchingData;

public final class GetApplicationMatchInputInteractor implements GetApplicationMatchInput {
    private final ApplicationStore applications;
    private final ResumeSnapshotGateway storage;

    public GetApplicationMatchInputInteractor(ApplicationStore applications, ResumeSnapshotGateway storage) {
        this.applications = applications;
        this.storage = storage;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<MatchingData, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private MatchingData handle(Input input) {
        var id = input.id();

        var app = applications.findById(id).orElseThrow(ApplicationException::notFound);
        return new MatchingData(ApplicationData.from(app), storage.download(app));
    }
}
