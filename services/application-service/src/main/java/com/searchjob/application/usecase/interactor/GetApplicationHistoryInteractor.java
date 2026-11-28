package com.searchjob.application.usecase.interactor;

import com.searchjob.application.usecase.boundary.GetApplicationHistory;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.gateway.ApplicationQueries;
import com.searchjob.application.usecase.model.UseCaseResults.History;
import java.util.List;

public final class GetApplicationHistoryInteractor implements GetApplicationHistory {
    private final ApplicationAccessPolicy access;
    private final ApplicationQueries applications;

    public GetApplicationHistoryInteractor(ApplicationAccessPolicy access, ApplicationQueries applications) {
        this.access = access;
        this.applications = applications;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<List<History>, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private List<History> handle(Input input) {
        var id = input.id();
        var auth = input.auth();
        var bearer = input.bearer();

        access.readable(id, auth, bearer);
        return applications.history(id);
    }
}
