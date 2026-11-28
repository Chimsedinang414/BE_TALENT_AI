package com.searchjob.application.usecase.interactor;

import com.searchjob.application.usecase.boundary.GetApplicationDetail;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;

public final class GetApplicationDetailInteractor implements GetApplicationDetail {
    private final ApplicationAccessPolicy access;

    public GetApplicationDetailInteractor(ApplicationAccessPolicy access) {
        this.access = access;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<ApplicationData, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private ApplicationData handle(Input input) {
        var id = input.id();
        var auth = input.auth();
        var bearer = input.bearer();
        return ApplicationData.from(access.readable(id, auth, bearer));
    }
}
