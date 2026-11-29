package com.searchjob.application.infrastructure.grpc;

import com.searchjob.application.interfaceadapter.controller.grpc.ApplicationMatchingGrpcService;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "matching.grpc.enabled", havingValue = "true")
public class ApplicationMatchingGrpcServer implements SmartLifecycle {
    private final Server server;
    private volatile boolean running;

    public ApplicationMatchingGrpcServer(ApplicationMatchingGrpcService service,
            @Value("${matching.grpc.host}") String host,
            @Value("${matching.grpc.port}") int port,
            @Value("${matching.grpc.service-token}") String token,
            @Value("${matching.grpc.allow-plaintext:false}") boolean plaintext,
            @Value("${matching.grpc.tls-certificate:}") String certificate,
            @Value("${matching.grpc.tls-private-key:}") String privateKey) {
        if (host.isBlank() || port < 0 || port > 65535) throw new IllegalArgumentException("Invalid matching gRPC address");
        if (plaintext && (!certificate.isBlank() || !privateKey.isBlank()))
            throw new IllegalArgumentException("Do not combine plaintext and TLS files");
        var builder = NettyServerBuilder.forAddress(new InetSocketAddress(host, port))
                .maxInboundMessageSize(16 * 1024)
                .addService(ServerInterceptors.intercept(service, new MatchingServiceAuthInterceptor(token)));
        if (!certificate.isBlank() && !privateKey.isBlank()) {
            builder.useTransportSecurity(new File(certificate), new File(privateKey));
        } else if (!certificate.isBlank() || !privateKey.isBlank() || !plaintext) {
            throw new IllegalArgumentException("Configure TLS files or explicitly allow plaintext for local development");
        }
        server = builder.build();
    }

    @Override public void start() {
        try { server.start(); running = true; }
        catch (IOException exception) { throw new IllegalStateException("Cannot start matching gRPC server", exception); }
    }
    @Override public void stop() {
        server.shutdown();
        try { if (!server.awaitTermination(5, TimeUnit.SECONDS)) server.shutdownNow(); }
        catch (InterruptedException exception) { server.shutdownNow(); Thread.currentThread().interrupt(); }
        finally { running = false; }
    }
    @Override public boolean isRunning() { return running; }
    public int port() { return server.getPort(); }
}
