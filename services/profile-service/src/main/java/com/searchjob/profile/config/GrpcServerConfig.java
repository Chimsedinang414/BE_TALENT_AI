package com.searchjob.profile.config;

import com.searchjob.profile.adapter.in.grpc.ProfileGrpcService;
import com.searchjob.profile.adapter.in.grpc.ProfileGrpcAuthInterceptor;
import com.searchjob.profile.security.JwtClaimsVerifier;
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
@ConditionalOnProperty(name = "profile.grpc.enabled", havingValue = "true")
public class GrpcServerConfig implements SmartLifecycle {
    private final Server server;
    private volatile boolean running;

    public GrpcServerConfig(ProfileGrpcService service,
            @Value("${profile.grpc.host}") String host, @Value("${profile.grpc.port}") int port,
            @Value("${profile.grpc.service-token}") String token,
            @Value("${profile.grpc.allow-plaintext:false}") boolean plaintext,
            @Value("${profile.grpc.tls-certificate:}") String certificate,
            @Value("${profile.grpc.tls-private-key:}") String privateKey, JwtClaimsVerifier verifier) {
        if (host.isBlank() || port < 0 || port > 65535)
            throw new IllegalArgumentException("Invalid Profile gRPC listen address");
        if (plaintext && (!certificate.isBlank() || !privateKey.isBlank()))
            throw new IllegalArgumentException("Do not combine plaintext with gRPC TLS files");
        var builder = NettyServerBuilder.forAddress(new InetSocketAddress(host, port))
                .maxInboundMessageSize(16 * 1024)
                .addService(ServerInterceptors.intercept(service, new ProfileGrpcAuthInterceptor(token, verifier)));
        if (!certificate.isBlank() && !privateKey.isBlank()) {
            builder.useTransportSecurity(new File(certificate), new File(privateKey));
        } else if (!certificate.isBlank() || !privateKey.isBlank() || !plaintext) {
            throw new IllegalArgumentException("Configure both gRPC TLS files, or explicitly allow plaintext for local development");
        }
        server = builder.build();
    }
    @Override public void start() {
        try { server.start(); running = true; }
        catch (IOException exception) { throw new IllegalStateException("Cannot start Profile gRPC server", exception); }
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
