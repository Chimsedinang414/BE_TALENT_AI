package com.searchjob.application;

import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.interfaceadapter.controller.grpc.ApplicationMatchingGrpcService;
import com.searchjob.application.infrastructure.grpc.MatchingServiceAuthInterceptor;
import com.searchjob.application.matching.grpc.ApplicationMatchingServiceGrpc;
import com.searchjob.application.matching.grpc.ApplicationMatchingProto.GetApplicationMatchInputRequest;
import com.searchjob.application.usecase.gateway.ApplicationQueries;
import com.searchjob.application.usecase.model.*;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import com.searchjob.application.usecase.gateway.ResumeSnapshotGateway;
import com.searchjob.application.usecase.interactor.GetApplicationMatchInputInteractor;
import com.searchjob.application.interfaceadapter.presenter.grpc.MatchingInputPresenter;
import java.util.Optional;
import com.searchjob.application.usecase.model.UseCaseResults.Download;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.MetadataUtils;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApplicationMatchingGrpcTest {
    @Test void requiresServiceTokenAndReturnsFreshApplicationInput() throws Exception {
        String token = "matching-grpc-test-token-at-least-32-characters";
        UUID applicationId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID applicantId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();
        var application = new JobApplication();
        application.setId(applicationId);
        application.setJobId(jobId);
        application.setApplicantId(applicantId);
        application.setResumeId(resumeId);
        application.setVersion(0L);
        application.setResumeVersion(3);
        application.setResumeFileName("candidate.pdf");
        application.setResumeContentType("application/pdf");
        application.setJobSnapshot(Map.of("title", "Java Developer"));
        application.setApplicantSnapshot(Map.of("fullName", "Candidate"));
        var store = mock(ApplicationQueries.class);
        var projection = new ApplicationReadModel(ApplicationData.from(application), new ResumeReference("key"));
        var storage = mock(ResumeSnapshotGateway.class);
        when(store.findById(applicationId)).thenReturn(Optional.of(projection));
        when(storage.download(projection.resume())).thenReturn(new Download("https://example.com/signed-cv", Instant.now().plusSeconds(300)));
        var useCase = new GetApplicationMatchInputInteractor(store, storage);

        Server server = NettyServerBuilder.forPort(0)
                .addService(ServerInterceptors.intercept(
                        new ApplicationMatchingGrpcService(useCase, new MatchingInputPresenter(new ObjectMapper())),
                        new MatchingServiceAuthInterceptor(token)))
                .build().start();
        ManagedChannel channel = ManagedChannelBuilder.forAddress("127.0.0.1", server.getPort()).usePlaintext().build();
        try {
            var request = GetApplicationMatchInputRequest.newBuilder().setApplicationId(applicationId.toString()).build();
            var unauthenticated = ApplicationMatchingServiceGrpc.newBlockingStub(channel);
            assertEquals(Status.Code.UNAUTHENTICATED,
                    Status.fromThrowable(assertThrows(StatusRuntimeException.class,
                            () -> unauthenticated.getApplicationMatchInput(request))).getCode());

            Metadata credentials = new Metadata();
            credentials.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
            var authorized = unauthenticated.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(credentials));
            var response = authorized.getApplicationMatchInput(request);
            assertEquals(applicationId.toString(), response.getApplicationId());
            assertEquals(jobId.toString(), response.getJobId());
            assertEquals(3, response.getResumeVersion());
            assertEquals("candidate.pdf", response.getResumeFileName());
            assertEquals("application/pdf", response.getResumeContentType());
            assertTrue(response.getJobSnapshotJson().contains("Java Developer"));
            assertEquals("https://example.com/signed-cv", response.getResumeDownloadUrl());
            verify(storage).download(projection.resume());
            when(store.findById(applicationId)).thenReturn(Optional.empty());
            assertEquals(Status.Code.UNAVAILABLE, Status.fromThrowable(assertThrows(StatusRuntimeException.class,
                    () -> authorized.getApplicationMatchInput(request))).getCode(), "Projection lag must trigger matching retries");
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
