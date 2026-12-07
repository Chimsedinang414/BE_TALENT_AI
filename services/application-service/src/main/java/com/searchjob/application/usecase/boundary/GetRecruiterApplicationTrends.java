package com.searchjob.application.usecase.boundary;

import com.searchjob.application.usecase.model.RecruiterStatistics.Trends;

public interface GetRecruiterApplicationTrends {
    record Input(String bearer, String period) {}
    <R> R execute(Input input, OutputBoundary<Trends, R> output);
}
