package com.civicshield.legacysim.store;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class WorkOrderStorePersistenceTest {

    @TempDir
    Path dir;

    private static JdbcTemplate open(String url) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, "sa", "");
        Flyway.configure().dataSource(dataSource).load().migrate();
        return new JdbcTemplate(dataSource);
    }

    @Test
    void workOrdersSurviveARestart() {
        String url = "jdbc:h2:file:" + dir.resolve("legacy").toAbsolutePath();
        JdbcTemplate first = open(url);
        StoredWorkOrderHolder created = new StoredWorkOrderHolder(new WorkOrderStore(first).createIfAbsent("case-1"));
        first.execute("SHUTDOWN");   // closes the database, like stopping the application

        JdbcTemplate second = open(url);
        try {
            WorkOrderStore reopened = new WorkOrderStore(second);

            assertThat(reopened.findById(created.order().workOrderId())).isPresent();
            assertThat(reopened.createIfAbsent("case-1").workOrderId()).isEqualTo(created.order().workOrderId());
            assertThat(reopened.createIfAbsent("case-2").workOrderId()).isNotEqualTo(created.order().workOrderId());
        } finally {
            second.execute("SHUTDOWN");
        }
    }

    @Test
    void unknownWorkOrderIsEmpty() {
        JdbcTemplate jdbc = open("jdbc:h2:mem:empty;DB_CLOSE_DELAY=-1");

        assertThat(new WorkOrderStore(jdbc).findById("WO-999999")).isEmpty();
    }

    @Test
    void concurrentRequestsForTheSameCaseGetTheSameWorkOrder() throws Exception {
        WorkOrderStore store = new WorkOrderStore(open("jdbc:h2:mem:concurrent;DB_CLOSE_DELAY=-1"));
        ExecutorService pool = Executors.newFixedThreadPool(10);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                results.add(pool.submit(() -> {
                    go.await();
                    return store.createIfAbsent("same-case").workOrderId();
                }));
            }
            go.countDown();
            List<String> ids = new ArrayList<>();
            for (Future<String> result : results) {
                ids.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(ids).hasSize(10).containsOnly(ids.get(0));
        } finally {
            pool.shutdownNow();
        }
    }

    private record StoredWorkOrderHolder(WorkOrderStore.StoredWorkOrder order) {
    }
}