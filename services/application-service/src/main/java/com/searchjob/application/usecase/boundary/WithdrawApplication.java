package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.Commands.Withdraw;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.util.UUID;

/** Input boundary for the withdraw workflow. */
public interface WithdrawApplication {
    record Input(UUID id, UUID user, Withdraw request, UUID correlation) {}
    <R> R execute(Input input, OutputBoundary<ApplicationData, R> output);
}
