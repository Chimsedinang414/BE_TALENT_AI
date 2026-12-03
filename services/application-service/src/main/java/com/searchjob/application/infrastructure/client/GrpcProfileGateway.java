package com.searchjob.application.infrastructure.client;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.profile.grpc.ProfileServiceGrpc;
import com.searchjob.profile.grpc.ProfileServiceProto.GetApplicationProfileSnapshotRequest;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.*;
import io.grpc.stub.MetadataUtils;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.File;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class GrpcProfileGateway implements ProfileGateway {
    private static final Metadata.Key<String> ERROR_CODE = Metadata.Key.of("error-code", Metadata.ASCII_STRING_MARSHALLER);
    private final ManagedChannel channel;
    private final ProfileServiceGrpc.ProfileServiceBlockingStub stub;
    private final Duration timeout;
    private final CompanyClient companies;

    public GrpcProfileGateway(@Value("${clients.profile.host}") String host, @Value("${clients.profile.port}") int port,
            @Value("${clients.profile.service-token}") String token, @Value("${clients.profile.plaintext}") boolean plaintext,
            @Value("${clients.profile.ca-certificate}") String ca, @Value("${clients.profile.timeout}") Duration timeout,
            CompanyClient companies) throws Exception {
        if (host.isBlank() || port < 1 || port > 65535) throw new IllegalArgumentException("Invalid Profile gRPC address");
        if (token == null || token.isBlank() || token.length() < 32 || !token.equals(token.strip()))
            throw new IllegalArgumentException("A valid PROFILE_GRPC_SERVICE_TOKEN is required");
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(30)) > 0)
            throw new IllegalArgumentException("Profile timeout must be >0 and <=30 seconds");
        var builder = NettyChannelBuilder.forAddress(host, port).maxInboundMessageSize(4 * 1024 * 1024).disableRetry();
        if (plaintext) {
            if (!ca.isBlank()) throw new IllegalArgumentException("Do not combine plaintext and a TLS CA");
            builder.usePlaintext();
        } else if (!ca.isBlank()) builder.sslContext(GrpcSslContexts.forClient().trustManager(new File(ca)).build());
        else builder.useTransportSecurity();
        channel = builder.build();
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("x-service-token", Metadata.ASCII_STRING_MARSHALLER), token);
        stub = ProfileServiceGrpc.newBlockingStub(channel).withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
        this.timeout = timeout;
        this.companies = companies;
    }

    @Override public ApplicationProfile applicationSnapshot(UUID resumeId, UUID user, String bearer) {
        if (bearer == null || !bearer.startsWith("Bearer "))
            throw new ApplicationException(ApplicationException.Kind.UNAUTHENTICATED, "INVALID_TOKEN", "Bearer token required");
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), bearer);
        try {
            var response = stub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                    .withDeadlineAfter(timeout.toMillis(), TimeUnit.MILLISECONDS)
                    .getApplicationProfileSnapshot(GetApplicationProfileSnapshotRequest.newBuilder()
                            .setUserId(user.toString()).setResumeId(resumeId.toString()).build());
            return ProfileSnapshotMapper.fromResponse(response, resumeId, user);
        } catch (StatusRuntimeException ex) { throw remote(ex); }
    }

    private static ApplicationException remote(StatusRuntimeException ex) {
        String code = ex.getTrailers() == null ? null : ex.getTrailers().get(ERROR_CODE);
        if (ex.getStatus().getCode() == Status.Code.NOT_FOUND) {
            if ("CV_NOT_FOUND".equals(code)) return new ApplicationException(ApplicationException.Kind.NOT_FOUND, code, "CV not found or not owned by you");
            if ("PROFILE_NOT_FOUND".equals(code)) return new ApplicationException(ApplicationException.Kind.NOT_FOUND, code, "Candidate profile not found");
        }
        if (ex.getStatus().getCode() == Status.Code.FAILED_PRECONDITION && "PROFILE_INCOMPLETE".equals(code))
            return new ApplicationException(ApplicationException.Kind.INVALID_INPUT, code, "Complete your name and email before applying");
        if (ex.getStatus().getCode() == Status.Code.UNAUTHENTICATED && "INVALID_TOKEN".equals(code))
            return new ApplicationException(ApplicationException.Kind.UNAUTHENTICATED, code, "Dependency rejected access token");
        if (ex.getStatus().getCode() == Status.Code.PERMISSION_DENIED && "FORBIDDEN".equals(code))
            return new ApplicationException(ApplicationException.Kind.FORBIDDEN, code, "Dependency denied access");
        return ApplicationException.unavailable("Profile Service");
    }

    @Override public UUID ownCompany(String bearer) { return companies.ownCompany(bearer); }

    @PreDestroy public void close() {
        channel.shutdown();
        try { if (!channel.awaitTermination(5, TimeUnit.SECONDS)) channel.shutdownNow(); }
        catch (InterruptedException ex) { channel.shutdownNow(); Thread.currentThread().interrupt(); }
    }
}
