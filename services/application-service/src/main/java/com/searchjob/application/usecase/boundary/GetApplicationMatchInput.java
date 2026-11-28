package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.UseCaseResults.MatchingData;
import java.util.UUID;

/** Input boundary for the matchingInput workflow. */
public interface GetApplicationMatchInput {
    record Input(UUID id) {}
    <R> R execute(Input input, OutputBoundary<MatchingData, R> output);
}
