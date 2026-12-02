package com.civicshield.cases.nearby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;

class NearbyReportsStreamerTest {

    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");
    private static final NearbyQuery QUERY = new NearbyQuery(36.8, 10.18, 100, 50, "r0");

    private static NearbyReport report(String id) {
        return new NearbyReport(id, "POTHOLE", 36.8001, 10.1801, T0);
    }

    private static NearbyReportsStreamer streamer(NearbyReportsClient client) {
        return new NearbyReportsStreamer(client, mock(ExecutorService.class), 7000);
    }

    @Test
    void sendsEachReportThenDoneAndCompletes() {
        NearbyReportsClient client = (query, correlationId, onReport) -> {
            onReport.accept(report("r1"));
            onReport.accept(report("r2"));
            return 2;
        };
        RecordingSink sink = new RecordingSink(Integer.MAX_VALUE);

        streamer(client).relay(QUERY, "c1", sink);

        assertThat(sink.names()).containsExactly("report", "report", "done");
        assertThat(sink.events.get(0).data())
                .isEqualTo(new NearbyEvents.ReportEvent("r1", "POTHOLE", 36.8001, 10.1801, T0));
        assertThat(sink.events.get(2).data()).isEqualTo(new NearbyEvents.DoneEvent(2));
        assertThat(sink.completed).isTrue();
    }

    @Test
    void anOutageAfterSomeReportsEndsWithAnErrorEvent() {
        NearbyReportsClient client = (query, correlationId, onReport) -> {
            onReport.accept(report("r1"));
            throw new NearbyReportsException(NearbyReportsException.Kind.UNAVAILABLE, "secret-detail");
        };
        RecordingSink sink = new RecordingSink(Integer.MAX_VALUE);

        streamer(client).relay(QUERY, "c1", sink);

        assertThat(sink.names()).containsExactly("report", "error");
        NearbyEvents.ErrorEvent error = (NearbyEvents.ErrorEvent) sink.events.get(1).data();
        assertThat(error.code()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(error.correlationId()).isEqualTo("c1");
        assertThat(error.message()).doesNotContain("secret-detail");
        assertThat(sink.completed).isTrue();
    }

    @Test
    void aTimeoutHasItsOwnCode() {
        NearbyReportsClient client = (query, correlationId, onReport) -> {
            throw new NearbyReportsException(NearbyReportsException.Kind.TIMEOUT, "slow");
        };
        RecordingSink sink = new RecordingSink(Integer.MAX_VALUE);

        streamer(client).relay(QUERY, "c1", sink);

        assertThat(((NearbyEvents.ErrorEvent) sink.events.get(0).data()).code()).isEqualTo("TIMEOUT");
    }

    @Test
    void aRejectedQueryOrAnUnexpectedFailureIsAnInternalError() {
        NearbyReportsClient rejected = (query, correlationId, onReport) -> {
            throw new NearbyReportsException(NearbyReportsException.Kind.REJECTED, "radius");
        };
        NearbyReportsClient broken = (query, correlationId, onReport) -> {
            throw new IllegalStateException("bug with a secret");
        };
        RecordingSink first = new RecordingSink(Integer.MAX_VALUE);
        RecordingSink second = new RecordingSink(Integer.MAX_VALUE);

        streamer(rejected).relay(QUERY, "c1", first);
        streamer(broken).relay(QUERY, "c1", second);

        assertThat(((NearbyEvents.ErrorEvent) first.events.get(0).data()).code()).isEqualTo("INTERNAL_ERROR");
        NearbyEvents.ErrorEvent error = (NearbyEvents.ErrorEvent) second.events.get(0).data();
        assertThat(error.code()).isEqualTo("INTERNAL_ERROR");
        assertThat(error.message()).doesNotContain("secret");
    }

    @Test
    void whenTheBrowserLeavesTheStreamStopsWithoutAnErrorEvent() {
        List<String> asked = new ArrayList<>();
        NearbyReportsClient client = (query, correlationId, onReport) -> {
            for (String id : List.of("r1", "r2", "r3")) {
                asked.add(id);
                onReport.accept(report(id));
            }
            return 3;
        };
        RecordingSink sink = new RecordingSink(1);

        streamer(client).relay(QUERY, "c1", sink);

        assertThat(sink.names()).containsExactly("report");
        assertThat(asked).containsExactly("r1", "r2");
        assertThat(sink.completed).isTrue();
    }

    @Test
    void aFullExecutorDoesNotBreakTheRequest() {
        ExecutorService full = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException()).when(full).execute(any());
        NearbyReportsStreamer streamer = new NearbyReportsStreamer(
                (query, correlationId, onReport) -> 0, full, 7000);

        assertThatCode(() -> streamer.open(QUERY, "c1")).doesNotThrowAnyException();
    }

    private record Event(String name, Object data) {
    }

    /** Records the events. After {@code allowed} events it behaves like a browser that has left. */
    private static final class RecordingSink implements NearbyReportsStreamer.EventSink {
        final List<Event> events = new ArrayList<>();
        boolean completed;
        private final int allowed;

        RecordingSink(int allowed) {
            this.allowed = allowed;
        }

        @Override
        public void send(String eventName, Object data) {
            if (events.size() >= allowed) {
                throw new NearbyReportsStreamer.ClientGoneException();
            }
            events.add(new Event(eventName, data));
        }

        @Override
        public void complete() {
            completed = true;
        }

        List<String> names() {
            return events.stream().map(Event::name).toList();
        }
    }
}
