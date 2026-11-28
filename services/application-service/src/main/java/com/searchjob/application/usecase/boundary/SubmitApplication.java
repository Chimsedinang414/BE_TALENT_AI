package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.Commands.Submit;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.util.UUID;

/** Input boundary for the submit workflow. */
public interface SubmitApplication {
    record Input(UUID user, String bearer, Submit request, UUID correlation) {}
    <R> R execute(Input input, OutputBoundary<ApplicationData, R> output);
}
