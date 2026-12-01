package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.Actor;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.util.UUID;

/** Input boundary for the detail workflow. */
public interface GetApplicationDetail {
    record Input(UUID id, Actor auth, String bearer) {}
    <R> R execute(Input input, OutputBoundary<ApplicationData, R> output);
}
