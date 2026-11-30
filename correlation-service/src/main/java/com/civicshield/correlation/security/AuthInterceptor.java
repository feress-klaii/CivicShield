package com.civicshield.correlation.security;

import java.util.Date;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;

public class AuthInterceptor implements ServerInterceptor {

    public static final Context.Key<String> CALLER = Context.key("caller-service");

    public static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    static final long MAX_LIFETIME_SECONDS = 300;
    static final String SERVICE_ROLE = "SERVICE";

    private static final Logger log = LoggerFactory.getLogger(AuthInterceptor.class);

    private final ServiceTokenValidator validator;

    public AuthInterceptor(ServiceTokenValidator validator) {
        this.validator = validator;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {

        String header = headers.get(AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return reject(call, Status.UNAUTHENTICATED.withDescription("missing bearer token"));
        }

        String role;
        String caller;
        try {
            Claims claims = validator.parse(header.substring("Bearer ".length()).trim());
            Date iat = claims.getIssuedAt();
            Date exp = claims.getExpiration();
            if (iat == null || exp == null
                    || (exp.getTime() - iat.getTime()) / 1000 > MAX_LIFETIME_SECONDS) {
                return reject(call, Status.UNAUTHENTICATED.withDescription("token lifetime not allowed"));
            }
            role = claims.get("role", String.class);
            caller = claims.getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return reject(call, Status.UNAUTHENTICATED.withDescription("invalid token"));
        }

        if (!SERVICE_ROLE.equals(role)) {
            return reject(call, Status.PERMISSION_DENIED.withDescription("service role required"));
        }

        Context ctx = Context.current().withValue(CALLER, caller == null ? "unknown" : caller);
        return Contexts.interceptCall(ctx, call, headers, next);
    }

    private static <ReqT, RespT> ServerCall.Listener<ReqT> reject(ServerCall<ReqT, RespT> call, Status status) {
        log.warn("gRPC call rejected: {} ({})", status.getCode(), status.getDescription());
        call.close(status, new Metadata());
        return new ServerCall.Listener<>() {
        };
    }
}