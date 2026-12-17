package com.searchjob.jobpostingservice.presentation.grpc;

import com.searchjob.job.grpc.JobServiceGrpc;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.usecase.JobQueryUseCase;
import io.grpc.*;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;

@Component
public class JobGrpcService extends JobServiceGrpc.JobServiceImplBase {
  private static final Logger log = LoggerFactory.getLogger(JobGrpcService.class);
  private final JobQueryUseCase queries;
  private final com.searchjob.jobpostingservice.application.usecase.JobEligibilityUseCase
      eligibility;

  public JobGrpcService(
      JobQueryUseCase queries,
      com.searchjob.jobpostingservice.application.usecase.JobEligibilityUseCase eligibility) {
    this.queries = queries;
    this.eligibility = eligibility;
  }

  @Override
  public void getJobStatus(
      GetJobStatusRequest request, StreamObserver<GetJobStatusResponse> observer) {
    respond(
        observer,
        () -> {
          var result = eligibility.status(id(request.getJobId()));
          return GetJobStatusResponse.newBuilder()
              .setJobId(result.jobId().toString())
              .setStatus(result.status())
              .setIsAccepting(result.accepting())
              .setCompanyId(result.companyId().toString())
              .setExpiresAt(result.expiresAt())
              .setRecruiterId(result.recruiterId() == null ? "" : result.recruiterId().toString())
              .build();
        });
  }

  @Override
  public void getJobSnapshot(
      GetJobSnapshotRequest request, StreamObserver<GetJobSnapshotResponse> observer) {
    respond(
        observer,
        () -> {
          var result = queries.snapshot(id(request.getJobId()));
          return GetJobSnapshotResponse.newBuilder()
              .setJobId(result.jobId().toString())
              .setTitle(result.title())
              .setDescription(result.description())
              .setRequirements(result.requirements())
              .setVersion(result.version())
              .setCompanyId(result.companyId().toString())
              .setCompanyName(result.companyName())
              .setLocation(result.location())
              .setEmploymentType(result.employmentType())
              .setExperienceLevel(result.experienceLevel())
              .addAllRequiredSkills(result.requiredSkills())
              .setSnapshotAt(result.snapshotAt())
              .build();
        });
  }

  private static UUID id(String value) {
    try {
      UUID id = UUID.fromString(value);
      if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
      return id;
    } catch (IllegalArgumentException exception) {
      throw Status.INVALID_ARGUMENT
          .withDescription("job_id must be a canonical UUID")
          .asRuntimeException();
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
    } catch (JobException exception) {
      if ("JOB_NOT_FOUND".equals(exception.getCode())) {
        observer.onError(
            Status.NOT_FOUND.withDescription(exception.getMessage()).asRuntimeException());
      } else if ("JOB_NEVER_PUBLISHED".equals(exception.getCode())) {
        observer.onError(
            Status.FAILED_PRECONDITION
                .withDescription(exception.getMessage())
                .asRuntimeException());
      } else {
        log.warn("gRPC job dependency unavailable", exception);
        observer.onError(
            Status.UNAVAILABLE.withDescription("Job dependency unavailable").asRuntimeException());
      }
    } catch (DataAccessException | CannotCreateTransactionException exception) {
      log.warn("gRPC job dependency unavailable", exception);
      observer.onError(
          Status.UNAVAILABLE.withDescription("Job dependency unavailable").asRuntimeException());
    } catch (RuntimeException exception) {
      log.error("Unexpected gRPC job error", exception);
      observer.onError(
          Status.INTERNAL.withDescription("Unable to process job request").asRuntimeException());
    }
  }
}
