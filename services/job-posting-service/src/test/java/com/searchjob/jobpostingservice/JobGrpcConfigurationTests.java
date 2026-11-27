package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.infrastructure.configuration.GrpcServerConfig;
import com.searchjob.jobpostingservice.application.service.JobQueryService;

import com.searchjob.jobpostingservice.presentation.grpc.*;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobGrpcConfigurationTests {
    static final String TOKEN = "configuration-test-service-token-32-characters";

    @Test void unsafeOrPartialTransportConfigurationIsRejected() {
        var service = new JobGrpcService(mock(JobQueryService.class));
        assertThrows(IllegalArgumentException.class,()->new GrpcServerConfig(service,"localhost",50054,TOKEN,false,"",""));
        assertThrows(IllegalArgumentException.class,()->new GrpcServerConfig(service,"localhost",50054,TOKEN,true,"cert.pem","key.pem"));
        assertThrows(IllegalArgumentException.class,()->new GrpcServerConfig(service,"localhost",50054,TOKEN,false,"cert.pem",""));
        assertThrows(IllegalArgumentException.class,()->new GrpcServerConfig(service,"localhost",-1,TOKEN,true,"",""));
        assertThrows(IllegalArgumentException.class,()->new ServiceAuthInterceptor("short"));
        assertThrows(IllegalArgumentException.class,()->new ServiceAuthInterceptor(TOKEN+" "));
    }

    @Test @SuppressWarnings("unchecked") void databaseOutageIsUnavailableWithoutLeakingDetails() {
        var queries = mock(JobQueryService.class);
        UUID id = UUID.randomUUID();
        when(queries.status(id)).thenThrow(new DataAccessResourceFailureException("private database details"));
        StreamObserver<GetJobStatusResponse> observer = mock(StreamObserver.class);
        new JobGrpcService(queries).getJobStatus(GetJobStatusRequest.newBuilder().setJobId(id.toString()).build(),observer);
        var failure = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(failure.capture()); verify(observer,never()).onNext(any());
        var error = (StatusRuntimeException)failure.getValue();
        assertEquals(Status.Code.UNAVAILABLE,error.getStatus().getCode());
        assertFalse(error.getStatus().getDescription().contains("private"));
    }
}
