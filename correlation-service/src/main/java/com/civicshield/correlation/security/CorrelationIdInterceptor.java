package com.civicshield.correlation.security;

import java.util.UUID;

import org.slf4j.MDC;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.ForwardingServerCall;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;

public class CorrelationIdInterceptor implements ServerInterceptor {

    public static final Context.Key<String> CORRELATION_ID = Context.key("correlation-id");
    public static final String MDC_KEY = "correlationId";

    public static final Metadata.Key<String> HEADER =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {

        final String id = resolve(headers.get(HEADER));
        Context ctx = Context.current().withValue(CORRELATION_ID, id);

        ServerCall<ReqT, RespT> echoing = new ForwardingServerCall.SimpleForwardingServerCall<>(call) {
            @Override
            public void sendHeaders(Metadata responseHeaders) {
                responseHeaders.put(HEADER, id);
                super.sendHeaders(responseHeaders);
            }

            @Override
            public void close(Status status, Metadata trailers) {
                if (!trailers.containsKey(HEADER)) {
                    trailers.put(HEADER, id);
                }
                super.close(status, trailers);
            }
        };

        ServerCall.Listener<ReqT> delegate;
        String previous = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, id);
        try {
            delegate = Contexts.interceptCall(ctx, echoing, headers, next);
        } finally {
            restore(previous);
        }

        return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(delegate) {
            @Override
            public void onMessage(ReqT message) {
                withMdc(id, () -> super.onMessage(message));
            }

            @Override
            public void onHalfClose() {
                withMdc(id, () -> super.onHalfClose());
            }

            @Override
            public void onCancel() {
                withMdc(id, () -> super.onCancel());
            }

            @Override
            public void onComplete() {
                withMdc(id, () -> super.onComplete());
            }

            @Override
            public void onReady() {
                withMdc(id, () -> super.onReady());
            }
        };
    }

    static String resolve(String incoming) {
        if (incoming != null) {
            try {
                return UUID.fromString(incoming).toString();
            } catch (IllegalArgumentException ignored) {
                // fall through and generate a new id
            }
        }
        return UUID.randomUUID().toString();
    }

    private static void withMdc(String id, Runnable action) {
        String previous = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, id);
        try {
            action.run();
        } finally {
            restore(previous);
        }
    }

    private static void restore(String previous) {
        if (previous == null) {
            MDC.remove(MDC_KEY);
        } else {
            MDC.put(MDC_KEY, previous);
        }
    }
}