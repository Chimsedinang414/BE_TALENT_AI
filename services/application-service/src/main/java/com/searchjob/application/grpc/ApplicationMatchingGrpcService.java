package com.searchjob.application.grpc;

import com.searchjob.application.matching.grpc.ApplicationMatchingServiceGrpc;
import com.searchjob.application.matching.grpc.ApplicationMatchingProto.GetApplicationMatchInputRequest;
import com.searchjob.application.matching.grpc.ApplicationMatchingProto.GetApplicationMatchInputResponse;
import com.searchjob.application.repository.ApplicationRepository;
import com.searchjob.application.service.ResumeStorage;
import com.searchjob.application.exception.ApplicationException;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Component
public class ApplicationMatchingGrpcService extends ApplicationMatchingServiceGrpc.ApplicationMatchingServiceImplBase {
    private static final Logger log = LoggerFactory.getLogger(ApplicationMatchingGrpcService.class);
    private final ApplicationRepository applications;
    private final ResumeStorage storage;
    private final ObjectMapper mapper;

    public ApplicationMatchingGrpcService(ApplicationRepository applications, ResumeStorage storage, ObjectMapper mapper) {
        this.applications = applications;
        this.storage = storage;
        this.mapper = mapper;
    }

    @Override
    public void getApplicationMatchInput(GetApplicationMatchInputRequest request,
            StreamObserver<GetApplicationMatchInputResponse> observer) {
        try {
            UUID applicationId = UUID.fromString(request.getApplicationId());
            if (!applicationId.toString().equalsIgnoreCase(request.getApplicationId())) {
                throw new IllegalArgumentException("Non-canonical application ID");
            }
            var application = applications.findById(applicationId).orElseThrow(ApplicationException::notFound);
            var download = storage.download(application);
            var response = GetApplicationMatchInputResponse.newBuilder()
                    .setApplicationId(application.getId().toString())
                    .setJobId(application.getJobId().toString())
                    .setApplicantId(application.getApplicantId().toString())
                    .setResumeId(application.getResumeId().toString())
                    .setResumeVersion(application.getResumeVersion())
                    .setJobSnapshotJson(mapper.writeValueAsString(application.getJobSnapshot()))
                    .setApplicantSnapshotJson(mapper.writeValueAsString(application.getApplicantSnapshot()))
                    .setResumeDownloadUrl(download.url())
                    .setResumeUrlExpiresAt(download.expiresAt().toString())
                    .setResumeFileName(application.getResumeFileName())
                    .setResumeContentType(application.getResumeContentType())
                    .build();
            observer.onNext(response);
            observer.onCompleted();
        } catch (IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("application_id must be a canonical UUID").asRuntimeException());
        } catch (ApplicationException exception) {
            Status status = exception.status() == 404 ? Status.NOT_FOUND : Status.UNAVAILABLE;
            observer.onError(status.withDescription(exception.getMessage()).asRuntimeException());
        } catch (RuntimeException exception) {
            log.error("Unable to prepare application matching input", exception);
            observer.onError(Status.INTERNAL.withDescription("Unable to prepare matching input").asRuntimeException());
        }
    }
}
