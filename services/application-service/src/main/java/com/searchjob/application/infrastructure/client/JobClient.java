package com.searchjob.application.infrastructure.client;

import com.searchjob.job.grpc.JobServiceGrpc;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import com.searchjob.application.domain.ApplicationException;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.*;
import io.grpc.stub.MetadataUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import jakarta.annotation.PreDestroy;
import java.io.File;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class JobClient {
    private final ManagedChannel channel;
    private final JobServiceGrpc.JobServiceBlockingStub stub;
    private final Duration timeout;
    public JobClient(@Value("${clients.jobs.host}") String host, @Value("${clients.jobs.port}") int port,
            @Value("${clients.jobs.service-token}") String token, @Value("${clients.jobs.plaintext}") boolean plaintext,
            @Value("${clients.jobs.ca-certificate}") String ca, @Value("${clients.jobs.timeout}") Duration timeout) throws Exception {
        if (token == null || token.isBlank() || token.length() < 32 || !token.equals(token.strip()))
            throw new IllegalArgumentException("A valid JOBS_GRPC_SERVICE_TOKEN is required");
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(30)) > 0)
            throw new IllegalArgumentException("Job timeout must be >0 and <=30 seconds");
        var builder = NettyChannelBuilder.forAddress(host, port).maxInboundMessageSize(1024 * 1024).disableRetry();
        if (plaintext) {
            if (!ca.isBlank()) throw new IllegalArgumentException("Do not combine plaintext and a TLS CA");
            builder.usePlaintext();
        } else if (!ca.isBlank()) builder.sslContext(GrpcSslContexts.forClient().trustManager(new File(ca)).build());
        else builder.useTransportSecurity();
        channel = builder.build();
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
        stub = JobServiceGrpc.newBlockingStub(channel).withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
        this.timeout = timeout;
    }
    public GetJobStatusResponse status(UUID job) {
        return call(() -> stub.withDeadlineAfter(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .getJobStatus(GetJobStatusRequest.newBuilder().setJobId(job.toString()).build()));
    }
    public GetJobSnapshotResponse snapshot(UUID job) {
        return call(() -> stub.withDeadlineAfter(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .getJobSnapshot(GetJobSnapshotRequest.newBuilder().setJobId(job.toString()).build()));
    }
    private <T> T call(Supplier<T> operation) {
        try { return operation.get(); }
        catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.NOT_FOUND) throw new ApplicationException(ApplicationException.Kind.NOT_FOUND, "JOB_NOT_FOUND", "Job not found");
            if (e.getStatus().getCode() == Status.Code.FAILED_PRECONDITION) throw new ApplicationException(ApplicationException.Kind.INVALID_INPUT, "JOB_CLOSED", "Job is not accepting applications");
            throw ApplicationException.unavailable("Job Service");
        }
    }
    @PreDestroy public void close() {
        channel.shutdown();
        try { if (!channel.awaitTermination(5, TimeUnit.SECONDS)) channel.shutdownNow(); }
        catch (InterruptedException e) { channel.shutdownNow(); Thread.currentThread().interrupt(); }
    }
}
