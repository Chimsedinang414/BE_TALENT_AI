package com.searchjob.jobpostingservice.grpc;

import com.searchjob.job.grpc.JobServiceGrpc;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import com.searchjob.jobpostingservice.exception.JobException;
import io.grpc.*;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import java.util.UUID;
import java.util.function.Supplier;

@Component
public class JobGrpcService extends JobServiceGrpc.JobServiceImplBase {
    private static final Logger log = LoggerFactory.getLogger(JobGrpcService.class);
    private final JobQueryService queries;
    public JobGrpcService(JobQueryService queries) { this.queries = queries; }

    @Override public void getJobStatus(GetJobStatusRequest request, StreamObserver<GetJobStatusResponse> observer) {
        respond(observer, () -> queries.status(id(request.getJobId())));
    }
    @Override public void getJobSnapshot(GetJobSnapshotRequest request, StreamObserver<GetJobSnapshotResponse> observer) {
        respond(observer, () -> queries.snapshot(id(request.getJobId())));
    }
    private static UUID id(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
            return id;
        } catch (IllegalArgumentException exception) {
            throw Status.INVALID_ARGUMENT.withDescription("job_id must be a canonical UUID").asRuntimeException();
        }
    }
    private <T> void respond(StreamObserver<T> observer, Supplier<T> operation) {
        try {
            if (Context.current().isCancelled()) return;
            T response = operation.get();
            if (Context.current().isCancelled()) return;
            observer.onNext(response);
            observer.onCompleted();
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (JobException | DataAccessException | CannotCreateTransactionException exception) {
            log.warn("gRPC job dependency unavailable", exception);
            observer.onError(Status.UNAVAILABLE.withDescription("Job dependency unavailable").asRuntimeException());
        } catch (RuntimeException exception) {
            log.error("Unexpected gRPC job error", exception);
            observer.onError(Status.INTERNAL.withDescription("Unable to process job request").asRuntimeException());
        }
    }
}
