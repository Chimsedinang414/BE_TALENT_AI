package com.searchjob.application.infrastructure.grpc;

import io.grpc.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class MatchingServiceAuthInterceptor implements ServerInterceptor {
    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private final byte[] expected;

    public MatchingServiceAuthInterceptor(String token) {
        if (token == null || token.isBlank() || token.length() < 32 || !token.equals(token.strip())) {
            throw new IllegalArgumentException("MATCHING_SERVICE_TOKEN must have at least 32 characters");
        }
        expected = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public <Request, Response> ServerCall.Listener<Request> interceptCall(
            ServerCall<Request, Response> call, Metadata headers, ServerCallHandler<Request, Response> next) {
        String supplied = headers.get(AUTHORIZATION);
        if (supplied == null || !MessageDigest.isEqual(expected, supplied.getBytes(StandardCharsets.UTF_8))) {
            call.close(Status.UNAUTHENTICATED.withDescription("Matching service credentials required"), new Metadata());
            return new ServerCall.Listener<>() {};
        }
        return next.startCall(call, headers);
    }
}
