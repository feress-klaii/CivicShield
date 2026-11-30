package com.civicshield.correlation.api;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.civicshield.correlation.security.AuthInterceptor;
import com.civicshield.correlation.security.CorrelationIdInterceptor;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;

/** Starts the gRPC server after the database is ready and stops it cleanly on shutdown. */
@Component
public class GrpcServerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GrpcServerLifecycle.class);

    private final CorrelationGrpcService service;
    private final AuthInterceptor auth;
    private final CorrelationIdInterceptor correlation;
    private final int port;
    private Server server;

    public GrpcServerLifecycle(CorrelationGrpcService service,
                               AuthInterceptor auth,
                               CorrelationIdInterceptor correlation,
                               @Value("${grpc.server.port}") int port) {
        this.service = service;
        this.auth = auth;
        this.correlation = correlation;
        this.port = port;
    }

    @Override
    public synchronized void start() {
        try {
            // The last interceptor in the list runs first: correlation id, then auth.
            server = ServerBuilder.forPort(port)
                    .addService(ServerInterceptors.intercept(service, auth, correlation))
                    .build().start();
            log.info("gRPC server listening on port {}", server.getPort());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start the gRPC server on port " + port, e);
        }
    }

    @Override
    public synchronized void stop() {
        if (server == null) {
            return;
        }
        server.shutdown();
        try {
            if (!server.awaitTermination(5, TimeUnit.SECONDS)) {
                server.shutdownNow();
            }
        } catch (InterruptedException e) {
            server.shutdownNow();
            Thread.currentThread().interrupt();
        }
        server = null;
    }

    @Override
    public synchronized boolean isRunning() {
        return server != null && !server.isShutdown();
    }

    /** The real port, which differs from the configured one when the configured port is 0. */
    public synchronized int getPort() {
        return server == null ? port : server.getPort();
    }
}