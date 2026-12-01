package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.Commands.UpdateStatus;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.util.UUID;

/** Input boundary for the update workflow. */
public interface UpdateApplicationStatus {
    record Input(UUID id, UUID user, String bearer, UpdateStatus request, UUID correlation) {}
    <R> R execute(Input input, OutputBoundary<ApplicationData, R> output);
}
