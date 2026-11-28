package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.boundary.GetApplicationMatchInput;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.gateway.ApplicationQueries;
import com.searchjob.application.usecase.gateway.ResumeSnapshotGateway;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import com.searchjob.application.usecase.model.UseCaseResults.MatchingData;

public final class GetApplicationMatchInputInteractor implements GetApplicationMatchInput {
    private final ApplicationQueries applications;
    private final ResumeSnapshotGateway storage;

    public GetApplicationMatchInputInteractor(ApplicationQueries applications, ResumeSnapshotGateway storage) {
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

        // The created business event may arrive before CDC has populated Elasticsearch.
        // UNAVAILABLE lets the matching consumer's existing retry policy handle that race.
        var app = applications.findById(id).orElseThrow(() -> ApplicationException.unavailable("Application projection"));
        return new MatchingData(app.data(), storage.download(app.resume()));
    }
}
