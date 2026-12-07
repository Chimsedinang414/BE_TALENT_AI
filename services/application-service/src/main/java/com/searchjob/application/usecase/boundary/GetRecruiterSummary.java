package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.RecruiterStatistics.Summary;

public interface GetRecruiterSummary {
    record Input(String bearer) {}
    <R> R execute(Input input, OutputBoundary<Summary, R> output);
}
