package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.UseCaseResults.*;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.Envelope;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public final class HistoryPresenter implements OutputBoundary<List<History>, Envelope<List<Responses.History>>> {
    public Envelope<List<Responses.History>> present(List<History> output) {
        return Envelope.of(output.stream().map(h -> new Responses.History(h.id(), h.previousStatus(), h.newStatus(), h.changedBy(), h.note(), h.createdAt(), h.applicationVersion())).toList());
    }
}
