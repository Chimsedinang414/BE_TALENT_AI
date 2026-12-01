package com.searchjob.application.interfaceadapter.presenter.grpc;

import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.model.UseCaseResults.MatchingData;
import com.searchjob.application.matching.grpc.ApplicationMatchingProto.GetApplicationMatchInputResponse;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class MatchingInputPresenter implements OutputBoundary<MatchingData, GetApplicationMatchInputResponse> {
    private final ObjectMapper mapper;
    public MatchingInputPresenter(ObjectMapper mapper) { this.mapper = mapper; }
    public GetApplicationMatchInputResponse present(MatchingData output) {
        var app = output.application();
        var download = output.download();
        return GetApplicationMatchInputResponse.newBuilder()
                .setApplicationId(app.id().toString()).setJobId(app.jobId().toString())
                .setApplicantId(app.applicantId().toString()).setResumeId(app.resumeId().toString())
                .setResumeVersion(app.resumeVersion()).setJobSnapshotJson(mapper.writeValueAsString(app.jobSnapshot()))
                .setApplicantSnapshotJson(mapper.writeValueAsString(app.applicantSnapshot()))
                .setResumeDownloadUrl(download.url()).setResumeUrlExpiresAt(download.expiresAt().toString())
                .setResumeFileName(app.resumeFileName()).setResumeContentType(app.resumeContentType()).build();
    }
}
