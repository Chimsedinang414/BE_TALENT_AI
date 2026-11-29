package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.ApplicationView;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.Envelope;
import org.springframework.stereotype.Component;

@Component
public final class ApplicationPresenter implements OutputBoundary<ApplicationData, Envelope<ApplicationView>> {
    public Envelope<ApplicationView> present(ApplicationData output) {
        return Envelope.of(ApplicationView.from(output));
    }
}
