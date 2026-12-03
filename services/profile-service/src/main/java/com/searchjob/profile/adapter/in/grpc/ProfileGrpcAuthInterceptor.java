package com.searchjob.profile.adapter.in.grpc;

import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.security.JwtClaimsVerifier;
import io.grpc.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.UUID;

public final class ProfileGrpcAuthInterceptor implements ServerInterceptor {
    public static final Context.Key<CandidateIdentity> CANDIDATE = Context.key("profile-candidate");
    public static final Metadata.Key<String> ERROR_CODE = Metadata.Key.of("error-code", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> SERVICE_TOKEN = Metadata.Key.of("x-service-token", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> AUTHORIZATION = Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private final byte[] expected;
    private final JwtClaimsVerifier verifier;

    public ProfileGrpcAuthInterceptor(String token, JwtClaimsVerifier verifier) {
        if (token == null || token.isBlank() || token.length() < 32 || !token.equals(token.strip()))
            throw new IllegalArgumentException("PROFILE_GRPC_SERVICE_TOKEN must have at least 32 characters");
        expected = token.getBytes(StandardCharsets.UTF_8);
        this.verifier = verifier;
    }

    @Override public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> call, Metadata headers, ServerCallHandler<Q, R> next) {
        String serviceToken = headers.get(SERVICE_TOKEN);
        if (serviceToken == null || !MessageDigest.isEqual(expected, serviceToken.getBytes(StandardCharsets.UTF_8)))
            return reject(call, Status.UNAUTHENTICATED, "SERVICE_UNAUTHENTICATED");
        CandidateIdentity candidate;
        try {
            String bearer = headers.get(AUTHORIZATION);
            var claims = verifier.verify(bearer);
            UUID.fromString(claims.getSubject());
            if (!(claims.get("roles") instanceof Collection<?> roles) || !roles.contains("CANDIDATE"))
                return reject(call, Status.PERMISSION_DENIED, "FORBIDDEN");
            candidate = new CandidateIdentity(claims.getSubject(), claims.get("email", String.class),
                    claims.get("displayName", String.class), claims.get("avatarUrl", String.class), bearer);
        } catch (RuntimeException ex) { return reject(call, Status.UNAUTHENTICATED, "INVALID_TOKEN"); }
        return Contexts.interceptCall(Context.current().withValue(CANDIDATE, candidate), call, headers, next);
    }

    private static <Q, R> ServerCall.Listener<Q> reject(ServerCall<Q, R> call, Status status, String code) {
        Metadata trailers = new Metadata();
        trailers.put(ERROR_CODE, code);
        call.close(status, trailers);
        return new ServerCall.Listener<>() {};
    }
}
