package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.RecruiterStatistics.Summary;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.*;
import org.springframework.stereotype.Component;

@Component
public final class RecruiterSummaryPresenter implements OutputBoundary<Summary, Envelope<RecruiterSummary>> {
    public Envelope<RecruiterSummary> present(Summary data) {
        return Envelope.of(new RecruiterSummary(data.totalApplications(), data.reviewing(), data.hired(), data.rejected()));
    }
}
