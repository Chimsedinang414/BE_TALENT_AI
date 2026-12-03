package com.searchjob.profile.adapter.in.grpc;

import com.searchjob.profile.application.port.in.ApplicationProfileUseCase;
import com.searchjob.profile.domain.exception.*;
import com.searchjob.profile.grpc.ProfileServiceGrpc;
import com.searchjob.profile.grpc.ProfileServiceProto.*;
import io.grpc.*;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public class ProfileGrpcService extends ProfileServiceGrpc.ProfileServiceImplBase {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProfileGrpcService.class);
    private final ApplicationProfileUseCase profiles;
    public ProfileGrpcService(ApplicationProfileUseCase profiles) { this.profiles = profiles; }

    @Override public void getApplicationProfileSnapshot(GetApplicationProfileSnapshotRequest request,
            StreamObserver<GetApplicationProfileSnapshotResponse> observer) {
        var candidate = ProfileGrpcAuthInterceptor.CANDIDATE.get();
        if (candidate == null) { fail(observer, Status.UNAUTHENTICATED, "INVALID_TOKEN"); return; }
        try {
            UUID.fromString(request.getUserId());
            UUID.fromString(request.getResumeId());
        } catch (IllegalArgumentException ex) { fail(observer, Status.INVALID_ARGUMENT, "INVALID_PROFILE_REQUEST"); return; }
        if (!UUID.fromString(candidate.userId()).equals(UUID.fromString(request.getUserId()))) {
            fail(observer, Status.PERMISSION_DENIED, "FORBIDDEN"); return;
        }
        GetApplicationProfileSnapshotResponse response;
        try {
            response = ProfileSnapshotMapper.toResponse(profiles.snapshot(candidate, request.getResumeId()));
        } catch (ResumeNotFoundException ex) { fail(observer, Status.NOT_FOUND, ex.getErrorCode()); return;
        } catch (ResourceNotFoundException ex) { fail(observer, Status.NOT_FOUND, ex.getErrorCode()); return;
        } catch (IncompleteProfileException ex) { fail(observer, Status.FAILED_PRECONDITION, ex.getErrorCode()); return;
        } catch (RuntimeException ex) {
            log.error("Unable to collect application profile snapshot", ex);
            fail(observer, Status.UNAVAILABLE, "DEPENDENCY_UNAVAILABLE"); return;
        }
        observer.onNext(response);
        observer.onCompleted();
    }

    private static void fail(StreamObserver<?> observer, Status status, String code) {
        Metadata trailers = new Metadata();
        trailers.put(ProfileGrpcAuthInterceptor.ERROR_CODE, code);
        observer.onError(status.asRuntimeException(trailers));
    }
}
