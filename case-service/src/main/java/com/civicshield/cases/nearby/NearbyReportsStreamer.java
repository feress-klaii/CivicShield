package com.civicshield.cases.nearby;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Bridges a gRPC server stream to Server-Sent Events. Browsers cannot speak gRPC,
 * so case-service reads the stream and forwards each message as an SSE event.
 */
@Component
public class NearbyReportsStreamer {

    private static final Logger log = LoggerFactory.getLogger(NearbyReportsStreamer.class);
    private static final String MDC_KEY = "correlationId";

    private final NearbyReportsClient client;
    private final ExecutorService executor;
    private final long emitterTimeoutMs;

    @Autowired
    public NearbyReportsStreamer(NearbyReportsClient client,
                                 @Value("${correlation.grpc.deadline-ms}") long deadlineMs) {
        // At most 4 streams run and 8 wait. The next one is refused, so one operator cannot exhaust the service.
        // The emitter outlives the gRPC deadline, so the deadline fires first and the operator gets a clear error.
        this(client, new ThreadPoolExecutor(4, 4, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(8),
                runnable -> {
                    Thread thread = new Thread(runnable, "nearby-stream");
                    thread.setDaemon(true);
                    return thread;
                }), deadlineMs + 2000);
    }

    NearbyReportsStreamer(NearbyReportsClient client, ExecutorService executor, long emitterTimeoutMs) {
        this.client = client;
        this.executor = executor;
        this.emitterTimeoutMs = emitterTimeoutMs;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    /** Returns at once. The events are sent from a separate thread as the gRPC stream delivers them. */
    public SseEmitter open(NearbyQuery query, String correlationId) {
        SseEmitter emitter = new SseEmitter(emitterTimeoutMs);
        EventSink sink = new EmitterSink(emitter);
        try {
            executor.execute(() -> relay(query, correlationId, sink));
        } catch (RejectedExecutionException e) {
            log.warn("Too many nearby-reports streams are open");
            try {
                sink.send("error", new NearbyEvents.ErrorEvent("TOO_MANY_STREAMS",
                        "Too many streams are open, try again shortly", correlationId));
            } catch (ClientGoneException ignored) {
                // Nobody is listening any more.
            }
            sink.complete();
        }
        return emitter;
    }

    void relay(NearbyQuery query, String correlationId, EventSink sink) {
        MDC.put(MDC_KEY, correlationId);
        try {
            int count = client.stream(query, correlationId,
                    report -> sink.send("report", NearbyEvents.ReportEvent.from(report)));
            sink.send("done", new NearbyEvents.DoneEvent(count));
        } catch (ClientGoneException e) {
            // The browser closed the page. The gRPC call was cancelled by the client.
            log.debug("The operator closed the nearby-reports stream");
        } catch (NearbyReportsException e) {
            sendError(sink, NearbyEvents.ErrorEvent.of(e.kind(), correlationId));
        } catch (RuntimeException e) {
            log.error("The nearby-reports stream failed", e);
            sendError(sink, NearbyEvents.ErrorEvent.of(NearbyReportsException.Kind.FAILED, correlationId));
        } finally {
            sink.complete();
            MDC.remove(MDC_KEY);
        }
    }

    private static void sendError(EventSink sink, NearbyEvents.ErrorEvent event) {
        try {
            sink.send("error", event);
        } catch (ClientGoneException ignored) {
            // Nobody is listening any more.
        }
    }

    /** Where the events go. A small interface so the relay can be tested without a web server. */
    interface EventSink {
        /** @throws ClientGoneException when the browser is no longer there */
        void send(String eventName, Object data);

        void complete();
    }

    static final class ClientGoneException extends RuntimeException {
        ClientGoneException() {
            super("client gone", null, false, false);
        }
    }

    private static final class EmitterSink implements EventSink {
        private final SseEmitter emitter;

        EmitterSink(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public void send(String eventName, Object data) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                throw new ClientGoneException();
            }
        }

        @Override
        public void complete() {
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // Already completed or timed out.
            }
        }
    }
}
