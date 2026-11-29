package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.ApplicationView;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.Envelope;
import org.springframework.stereotype.Component;

@Component
public final class ApplicationPagePresenter implements OutputBoundary<PageData<ApplicationData>, Envelope<Responses.PageData<ApplicationView>>> {
    public Envelope<Responses.PageData<ApplicationView>> present(PageData<ApplicationData> output) {
        return Envelope.of(new Responses.PageData<>(output.items().stream().map(ApplicationView::from).toList(), output.page(), output.size(), output.totalElements(), output.totalPages()));
    }
}
