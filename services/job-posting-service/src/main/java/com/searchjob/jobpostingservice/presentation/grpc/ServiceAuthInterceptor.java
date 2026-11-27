package com.searchjob.jobpostingservice.presentation.grpc;

import io.grpc.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Dedicated service credential, independent of end-user access/refresh JWTs. */
public final class ServiceAuthInterceptor implements ServerInterceptor {
    public static final Metadata.Key<String> AUTHORIZATION = Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private final byte[] expected;
    public ServiceAuthInterceptor(String token) {
        if (token == null || token.isBlank() || token.length() < 32 || !token.equals(token.strip()))
            throw new IllegalArgumentException("JOBS_GRPC_SERVICE_TOKEN must contain at least 32 characters without surrounding whitespace");
        expected = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }
    @Override public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
        String authorization = headers.get(AUTHORIZATION);
        if (authorization == null || !MessageDigest.isEqual(expected, authorization.getBytes(StandardCharsets.UTF_8))) {
            call.close(Status.UNAUTHENTICATED.withDescription("Valid service credentials required"), new Metadata());
            return new ServerCall.Listener<>() {};
        }
        return next.startCall(call, headers);
    }
}
