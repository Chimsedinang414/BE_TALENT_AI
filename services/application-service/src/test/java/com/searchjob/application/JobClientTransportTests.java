package com.searchjob.application;

import com.searchjob.application.infrastructure.client.JobClient;
import com.searchjob.application.domain.ApplicationException;
import com.searchjob.job.grpc.JobServiceGrpc;
import com.searchjob.job.grpc.JobServiceOuterClass.*;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import java.io.File;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class JobClientTransportTests {
    static final String TOKEN="client-transport-test-credential-32-characters";
    static final String CERT="src/test/resources/grpc/test-cert.pem";
    static final String KEY="src/test/resources/grpc/test-key.pem";
    static final UUID JOB=UUID.randomUUID();
    @Test void actualTlsAndServiceCredentialWorkForBothRpcMethods() throws Exception {
        ServerInterceptor authentication=new ServerInterceptor() {
            @Override public <Q,R> ServerCall.Listener<Q> interceptCall(ServerCall<Q,R> call,Metadata headers,ServerCallHandler<Q,R> next) {
                if (!("Bearer "+TOKEN).equals(headers.get(Metadata.Key.of("authorization",Metadata.ASCII_STRING_MARSHALLER)))) {
                    call.close(Status.UNAUTHENTICATED,new Metadata()); return new ServerCall.Listener<>() {};
                }
                return next.startCall(call,headers);
            }
        };
        var server=NettyServerBuilder.forPort(0).useTransportSecurity(new File(CERT),new File(KEY))
                .addService(ServerInterceptors.intercept(new JobServiceGrpc.JobServiceImplBase() {
                    @Override public void getJobStatus(GetJobStatusRequest r,StreamObserver<GetJobStatusResponse> o) {
                        o.onNext(GetJobStatusResponse.newBuilder().setJobId(r.getJobId()).setIsAccepting(true).build()); o.onCompleted();
                    }
                    @Override public void getJobSnapshot(GetJobSnapshotRequest r,StreamObserver<GetJobSnapshotResponse> o) {
                        o.onNext(GetJobSnapshotResponse.newBuilder().setJobId(r.getJobId()).setTitle("TLS Job").build()); o.onCompleted();
                    }
                },authentication)).build().start();
        var client=new JobClient("localhost",server.getPort(),TOKEN,false,CERT,Duration.ofSeconds(3));
        var wrong=new JobClient("localhost",server.getPort(),TOKEN+"wrong",false,CERT,Duration.ofSeconds(3));
        try {
            assertTrue(client.status(JOB).getIsAccepting()); assertEquals("TLS Job",client.snapshot(JOB).getTitle());
            assertEquals(ApplicationException.Kind.UNAVAILABLE,assertThrows(ApplicationException.class,()->wrong.status(JOB)).kind());
        } finally { client.close(); wrong.close(); server.shutdownNow().awaitTermination(5,TimeUnit.SECONDS); }
    }
    @Test void rpcErrorsMapToRestBusinessErrors() throws Exception {
        var server=ServerBuilder.forPort(0).addService(new JobServiceGrpc.JobServiceImplBase() {
            @Override public void getJobStatus(GetJobStatusRequest r,StreamObserver<GetJobStatusResponse> o) { o.onError(Status.NOT_FOUND.asRuntimeException()); }
            @Override public void getJobSnapshot(GetJobSnapshotRequest r,StreamObserver<GetJobSnapshotResponse> o) { o.onError(Status.FAILED_PRECONDITION.asRuntimeException()); }
        }).build().start();
        var client=new JobClient("localhost",server.getPort(),TOKEN,true,"",Duration.ofSeconds(1));
        try {
            assertEquals("JOB_NOT_FOUND",assertThrows(ApplicationException.class,()->client.status(JOB)).code());
            assertEquals("JOB_CLOSED",assertThrows(ApplicationException.class,()->client.snapshot(JOB)).code());
        } finally { client.close(); server.shutdownNow().awaitTermination(5,TimeUnit.SECONDS); }
    }
    @Test void unreachableServerHasBoundedDeadline() throws Exception {
        var server=ServerBuilder.forPort(0).addService(new JobServiceGrpc.JobServiceImplBase() {}).build().start();
        int port=server.getPort(); server.shutdownNow().awaitTermination(5,TimeUnit.SECONDS);
        var client=new JobClient("127.0.0.1",port,TOKEN,true,"",Duration.ofMillis(100));
        long start=System.nanoTime();
        try {
            assertEquals(ApplicationException.Kind.UNAVAILABLE,assertThrows(ApplicationException.class,()->client.status(JOB)).kind());
            assertTrue(Duration.ofNanos(System.nanoTime()-start).compareTo(Duration.ofSeconds(3))<0);
        } finally { client.close(); }
    }
    @Test void unsafeOrInvalidClientConfigurationIsRejected() {
        assertThrows(IllegalArgumentException.class,()->new JobClient("localhost",50054,"short",true,"",Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class,()->new JobClient("localhost",50054,TOKEN,true,CERT,Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class,()->new JobClient("localhost",50054,TOKEN,true,"",Duration.ZERO));
    }
}
