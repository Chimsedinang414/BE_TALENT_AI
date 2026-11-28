package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.Actor;
import com.searchjob.application.usecase.model.UseCaseResults.History;
import java.util.List;
import java.util.UUID;

/** Input boundary for the history workflow. */
public interface GetApplicationHistory {
    record Input(UUID id, Actor auth, String bearer) {}
    <R> R execute(Input input, OutputBoundary<List<History>, R> output);
}
