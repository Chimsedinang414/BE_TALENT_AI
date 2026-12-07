package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.RecruiterStatistics.Trends;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.*;
import org.springframework.stereotype.Component;

@Component
public final class RecruiterTrendsPresenter implements OutputBoundary<Trends, Envelope<RecruiterTrends>> {
    public Envelope<RecruiterTrends> present(Trends data) {
        return Envelope.of(new RecruiterTrends(data.period(), data.interval(), data.timezone(), data.from(), data.to(),
                data.totalApplications(), data.buckets().stream().map(b -> new ApplicationCountBucket(b.date(), b.count())).toList()));
    }
}
