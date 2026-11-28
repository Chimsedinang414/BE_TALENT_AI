package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.Envelope;
import org.springframework.stereotype.Component;

@Component
public final class DownloadPresenter implements OutputBoundary<Download, Envelope<Responses.Download>> {
    public Envelope<Responses.Download> present(Download output) {
        return Envelope.of(new Responses.Download(output.url(), output.expiresAt()));
    }
}
