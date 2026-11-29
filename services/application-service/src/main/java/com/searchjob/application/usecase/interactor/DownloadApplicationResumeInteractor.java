package com.searchjob.application.usecase.interactor;

import com.searchjob.application.usecase.boundary.DownloadApplicationResume;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.gateway.ResumeSnapshotGateway;
import com.searchjob.application.usecase.model.UseCaseResults.Download;

public final class DownloadApplicationResumeInteractor implements DownloadApplicationResume {
    private final ApplicationAccessPolicy access;
    private final ResumeSnapshotGateway storage;

    public DownloadApplicationResumeInteractor(ApplicationAccessPolicy access, ResumeSnapshotGateway storage) {
        this.access = access;
        this.storage = storage;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<Download, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private Download handle(Input input) {
        var id = input.id();
        var auth = input.auth();
        var bearer = input.bearer();
        return storage.download(access.readable(id, auth, bearer).resume());
    }
}
