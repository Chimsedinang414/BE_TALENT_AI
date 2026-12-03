package com.searchjob.application;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.infrastructure.client.CompanyClient;
import com.searchjob.application.infrastructure.client.GrpcProfileGateway;
import com.searchjob.profile.grpc.ProfileServiceGrpc;
import com.searchjob.profile.grpc.ProfileServiceProto.*;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import java.io.File;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class ProfileClientTransportTests {
    private static final String TOKEN = "profile-client-test-service-token-at-least-32";
    private static final UUID USER = UUID.randomUUID(), RESUME = UUID.randomUUID();
    private static final Metadata.Key<String> ERROR_CODE = Metadata.Key.of("error-code", Metadata.ASCII_STRING_MARSHALLER);
    private static final String CERT = "src/test/resources/grpc/test-cert.pem", KEY = "src/test/resources/grpc/test-key.pem";

    private static GetApplicationProfileSnapshotResponse response() {
        return GetApplicationProfileSnapshotResponse.newBuilder()
                .setCandidate(CandidateSnapshot.newBuilder().setUserId(USER.toString()).setFullName("Candidate").setEmail("candidate@example.com")
                        .addEducations(EducationSnapshot.newBuilder().setId("edu").setUserId(USER.toString()).setSchool("University").setIsStudying(true))
                        .addExperiences(ExperienceSnapshot.newBuilder().setId("exp").setUserId(USER.toString()).setTitle("Developer").setCurrent(true))
                        .addCertificates(CertificateSnapshot.newBuilder().setId("cert").setUserId(USER.toString()).setName("Java")))
                .setResume(SelectedResume.newBuilder().setId(RESUME.toString()).setUserId(USER.toString()).setFileUrl("https://example.com/selected.pdf")
                        .setStorageProvider("CLOUDINARY").setCloudinaryPublicId("selected").setFileName("selected.pdf")
                        .setContentType("application/pdf").setSizeBytes(123).setVersion(3)).build();
    }
    private static ProfileServiceGrpc.ProfileServiceImplBase returns(GetApplicationProfileSnapshotResponse response) {
        return new ProfileServiceGrpc.ProfileServiceImplBase() {
            @Override public void getApplicationProfileSnapshot(GetApplicationProfileSnapshotRequest request,
                    StreamObserver<GetApplicationProfileSnapshotResponse> observer) { observer.onNext(response); observer.onCompleted(); }
        };
    }
    private static GrpcProfileGateway client(int port, String token, boolean plaintext, String ca, Duration timeout) throws Exception {
        return new GrpcProfileGateway("localhost", port, token, plaintext, ca, timeout, mock(CompanyClient.class));
    }

    @Test void oneTlsRpcCarriesBothCredentialsAndPreservesSnapshotShape() throws Exception {
        var calls = new AtomicInteger();
        var server = NettyServerBuilder.forPort(0).useTransportSecurity(new File(CERT), new File(KEY))
                .addService(ServerInterceptors.intercept(returns(response()), new ServerInterceptor() {
                    @Override public <Q,R> ServerCall.Listener<Q> interceptCall(ServerCall<Q,R> call, Metadata headers, ServerCallHandler<Q,R> next) {
                        calls.incrementAndGet();
                        assertEquals(TOKEN, headers.get(Metadata.Key.of("x-service-token", Metadata.ASCII_STRING_MARSHALLER)));
                        assertEquals("Bearer candidate-token", headers.get(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER)));
                        return next.startCall(call, headers);
                    }
                })).build().start();
        var client = client(server.getPort(), TOKEN, false, CERT, Duration.ofSeconds(3));
        try {
            var result = client.applicationSnapshot(RESUME, USER, "Bearer candidate-token");
            assertEquals(1, calls.get()); assertEquals(RESUME, result.resume().id()); assertEquals(3, result.resume().version());
            var snapshot = result.candidateSnapshot();
            assertEquals(Set.of("userId", "fullName", "email", "phone", "headline", "avatarUrl", "skills", "yearsOfExperience",
                    "educations", "experiences", "certificates"), snapshot.keySet());
            assertNull(snapshot.get("yearsOfExperience")); assertNull(snapshot.get("avatarUrl")); assertEquals(List.of(), snapshot.get("skills"));
            var education = (Map<?, ?>) ((List<?>) snapshot.get("educations")).get(0);
            assertEquals(true, education.get("isStudying")); assertTrue(education.containsKey("endDate")); assertNull(education.get("endDate"));
            var experience = (Map<?, ?>) ((List<?>) snapshot.get("experiences")).get(0);
            assertEquals(true, experience.get("current"));
            var certificate = (Map<?, ?>) ((List<?>) snapshot.get("certificates")).get(0);
            assertTrue(certificate.containsKey("attachmentUrl")); assertNull(certificate.get("attachmentUrl"));
        } finally { client.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); }
    }

    @Test void mismatchedOwnerResumeOrIncompleteResponseIsRejected() throws Exception {
        var base = response();
        var other = UUID.randomUUID().toString();
        var responses = List.of(GetApplicationProfileSnapshotResponse.getDefaultInstance(),
                base.toBuilder().setCandidate(base.getCandidate().toBuilder().setUserId(other)).build(),
                base.toBuilder().setResume(base.getResume().toBuilder().setUserId(other)).build(),
                base.toBuilder().setResume(base.getResume().toBuilder().setId(other)).build(),
                base.toBuilder().setCandidate(base.getCandidate().toBuilder().setEducations(0,
                        base.getCandidate().getEducations(0).toBuilder().setUserId(other))).build());
        for (var response : responses) {
            var server = ServerBuilder.forPort(0).addService(returns(response)).build().start();
            var client = client(server.getPort(), TOKEN, true, "", Duration.ofSeconds(3));
            try { assertEquals("DEPENDENCY_UNAVAILABLE", assertThrows(ApplicationException.class,
                    () -> client.applicationSnapshot(RESUME, USER, "Bearer user")).code()); }
            finally { client.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); }
        }
    }

    @Test void mapsBusinessErrorsWithoutTreatingServiceCredentialFailureAsUserLogout() throws Exception {
        var cases = List.of(new Object[]{Status.NOT_FOUND, "CV_NOT_FOUND", "CV_NOT_FOUND"},
                new Object[]{Status.NOT_FOUND, "PROFILE_NOT_FOUND", "PROFILE_NOT_FOUND"},
                new Object[]{Status.FAILED_PRECONDITION, "PROFILE_INCOMPLETE", "PROFILE_INCOMPLETE"},
                new Object[]{Status.UNAUTHENTICATED, "INVALID_TOKEN", "INVALID_TOKEN"},
                new Object[]{Status.PERMISSION_DENIED, "FORBIDDEN", "FORBIDDEN"},
                new Object[]{Status.UNAUTHENTICATED, "SERVICE_UNAUTHENTICATED", "DEPENDENCY_UNAVAILABLE"},
                new Object[]{Status.UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "DEPENDENCY_UNAVAILABLE"});
        for (var item : cases) {
            var server = ServerBuilder.forPort(0).addService(new ProfileServiceGrpc.ProfileServiceImplBase() {
                @Override public void getApplicationProfileSnapshot(GetApplicationProfileSnapshotRequest request,
                        StreamObserver<GetApplicationProfileSnapshotResponse> observer) {
                    var trailers = new Metadata(); trailers.put(ERROR_CODE, (String) item[1]);
                    observer.onError(((Status) item[0]).asRuntimeException(trailers));
                }
            }).build().start();
            var client = client(server.getPort(), TOKEN, true, "", Duration.ofSeconds(3));
            try { assertEquals(item[2], assertThrows(ApplicationException.class,
                    () -> client.applicationSnapshot(RESUME, USER, "Bearer user")).code()); }
            finally { client.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); }
        }
    }

    @Test void stalledRpcHasBoundedDeadlineAndIsNotRetried() throws Exception {
        var calls = new AtomicInteger();
        var server = ServerBuilder.forPort(0).addService(new ProfileServiceGrpc.ProfileServiceImplBase() {
            @Override public void getApplicationProfileSnapshot(GetApplicationProfileSnapshotRequest request,
                    StreamObserver<GetApplicationProfileSnapshotResponse> observer) { calls.incrementAndGet(); }
        }).build().start();
        var client = client(server.getPort(), TOKEN, true, "", Duration.ofMillis(300));
        long start = System.nanoTime();
        try {
            assertEquals(ApplicationException.Kind.UNAVAILABLE, assertThrows(ApplicationException.class,
                    () -> client.applicationSnapshot(RESUME, USER, "Bearer user")).kind());
            assertTrue(Duration.ofNanos(System.nanoTime() - start).compareTo(Duration.ofSeconds(3)) < 0);
            assertEquals(1, calls.get());
        } finally { client.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); }
    }

    @Test void unsafeConfigurationIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> client(50052, "short", true, "", Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> client(50052, TOKEN, true, CERT, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> client(50052, TOKEN, true, "", Duration.ZERO));
    }
}
