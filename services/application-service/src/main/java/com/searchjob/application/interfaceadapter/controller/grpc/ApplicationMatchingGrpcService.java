package com.searchjob.application.interfaceadapter.controller.grpc;

import com.searchjob.application.matching.grpc.ApplicationMatchingServiceGrpc;
import com.searchjob.application.matching.grpc.ApplicationMatchingProto.GetApplicationMatchInputRequest;
import com.searchjob.application.matching.grpc.ApplicationMatchingProto.GetApplicationMatchInputResponse;
import com.searchjob.application.usecase.boundary.GetApplicationMatchInput;
import com.searchjob.application.interfaceadapter.presenter.grpc.MatchingInputPresenter;
import com.searchjob.application.domain.ApplicationException;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ApplicationMatchingGrpcService extends ApplicationMatchingServiceGrpc.ApplicationMatchingServiceImplBase {
    private static final Logger log = LoggerFactory.getLogger(ApplicationMatchingGrpcService.class);
    private final GetApplicationMatchInput applications;
    private final MatchingInputPresenter presenter;

    public ApplicationMatchingGrpcService(GetApplicationMatchInput applications, MatchingInputPresenter presenter) {
        this.applications = applications;
        this.presenter = presenter;
    }

    @Override
    public void getApplicationMatchInput(GetApplicationMatchInputRequest request,
            StreamObserver<GetApplicationMatchInputResponse> observer) {
        try {
            UUID applicationId = UUID.fromString(request.getApplicationId());
            if (!applicationId.toString().equalsIgnoreCase(request.getApplicationId())) {
                throw new IllegalArgumentException("Non-canonical application ID");
            }
            var response = applications.execute(new GetApplicationMatchInput.Input(applicationId), presenter);
            observer.onNext(response);
            observer.onCompleted();
        } catch (IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("application_id must be a canonical UUID").asRuntimeException());
        } catch (ApplicationException exception) {
            Status status = exception.kind() == ApplicationException.Kind.NOT_FOUND ? Status.NOT_FOUND : Status.UNAVAILABLE;
            observer.onError(status.withDescription(exception.getMessage()).asRuntimeException());
        } catch (RuntimeException exception) {
            log.error("Unable to prepare application matching input", exception);
            observer.onError(Status.INTERNAL.withDescription("Unable to prepare matching input").asRuntimeException());
        }
    }
}
