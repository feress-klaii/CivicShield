package com.civicshield.cases.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.civicshield.cases.repository.IncidentReportRepository;
import com.civicshield.cases.workorder.WorkOrderGateway;
import com.civicshield.cases.workorder.WorkOrderResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "security.jwt.secret=" + IncidentGroupingTest.SECRET)
@AutoConfigureMockMvc
@Testcontainers
class IncidentGroupingTest {

    static final String SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private IncidentReportRepository links;

    @MockBean
    private WorkOrderGateway gateway;

    @BeforeEach
    void stubGateway() {
        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-1"));
    }

    private static String token(String subject, String role, Duration lifetime) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(lifetime)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();
    }

    private static String serviceBearer() {
        return "Bearer " + token("report-service", "SERVICE", Duration.ofMinutes(5));
    }

    private static String operatorBearer() {
        return "Bearer " + token(UUID.randomUUID().toString(), "OPERATOR", Duration.ofMinutes(15));
    }

    private static String body(UUID reportId, String category, String clusterId, String priority) {
        String cluster = clusterId == null ? "" : ",\"clusterId\":\"" + clusterId + "\"";
        return "{\"reportId\":\"" + reportId + "\",\"reporterUserId\":\"" + reportId
                + "\",\"category\":\"" + category
                + "\",\"description\":\"Large pothole near the school\",\"latitude\":36.8,\"longitude\":10.18,"
                + "\"priority\":\"" + priority + "\"" + cluster + "}";
    }

    private MvcResult createIncident(UUID reportId, String category, String clusterId, String priority)
            throws Exception {
        return mvc.perform(post("/api/v1/internal/incidents")
                        .header(HttpHeaders.AUTHORIZATION, serviceBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(reportId, category, clusterId, priority)))
                .andReturn();
    }

    private void changeStatus(String incidentId, String newStatus) throws Exception {
        mvc.perform(patch("/api/v1/incidents/" + incidentId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, operatorBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + newStatus + "\"}"))
                .andExpect(status().isOk());
    }

    private JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    private static int httpStatus(MvcResult result) {
        return result.getResponse().getStatus();
    }

    @Test
    void relatedReportIsAttachedWithoutANewWorkOrder() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        MvcResult first = createIncident(a, "POTHOLE", null, "MEDIUM");
        MvcResult second = createIncident(b, "POTHOLE", a.toString(), "MEDIUM");

        assertEquals(201, httpStatus(first));
        assertEquals(200, httpStatus(second));
        assertEquals(json(first).get("id").asText(), json(second).get("id").asText());
        // The response describes the incident, so it carries the first report's id.
        assertEquals(a.toString(), json(second).get("reportId").asText());
        verify(gateway, times(1)).create(any());
    }

    @Test
    void anotherCategoryDoesNotJoinTheIncident() throws Exception {
        UUID a = UUID.randomUUID();
        MvcResult first = createIncident(a, "POTHOLE", null, "MEDIUM");
        MvcResult second = createIncident(UUID.randomUUID(), "WASTE", a.toString(), "MEDIUM");

        assertEquals(201, httpStatus(second));
        assertNotEquals(json(first).get("id").asText(), json(second).get("id").asText());
    }

    @Test
    void reportsSharingAClusterIdGroupEvenWhenNoneOfThemIsTheClusterId() throws Exception {
        String cluster = "cluster-" + UUID.randomUUID();
        MvcResult x = createIncident(UUID.randomUUID(), "POTHOLE", cluster, "MEDIUM");
        MvcResult y = createIncident(UUID.randomUUID(), "POTHOLE", cluster, "MEDIUM");

        assertEquals(201, httpStatus(x));
        assertEquals(200, httpStatus(y));
        assertEquals(json(x).get("id").asText(), json(y).get("id").asText());
        verify(gateway, times(1)).create(any());
    }

    @Test
    void aResolvedIncidentIsNotReused() throws Exception {
        UUID a = UUID.randomUUID();
        MvcResult first = createIncident(a, "POTHOLE", null, "MEDIUM");
        String id = json(first).get("id").asText();
        changeStatus(id, "IN_PROGRESS");
        changeStatus(id, "RESOLVED");

        MvcResult second = createIncident(UUID.randomUUID(), "POTHOLE", a.toString(), "MEDIUM");

        assertEquals(201, httpStatus(second));
        assertNotEquals(id, json(second).get("id").asText());
    }

    @Test
    void retryingAnAttachedReportReturnsTheSameIncidentAndLinksItOnce() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        MvcResult first = createIncident(a, "POTHOLE", null, "MEDIUM");
        String id = json(first).get("id").asText();

        MvcResult once = createIncident(b, "POTHOLE", a.toString(), "MEDIUM");
        MvcResult twice = createIncident(b, "POTHOLE", a.toString(), "MEDIUM");

        assertEquals(200, httpStatus(once));
        assertEquals(200, httpStatus(twice));
        assertEquals(id, json(twice).get("id").asText());
        assertEquals(1, links.countByIncidentId(UUID.fromString(id)));
    }

    @Test
    void anAttachedReportCannotRaiseThePriority() throws Exception {
        UUID a = UUID.randomUUID();
        MvcResult first = createIncident(a, "POTHOLE", null, "LOW");
        String id = json(first).get("id").asText();

        createIncident(UUID.randomUUID(), "POTHOLE", a.toString(), "URGENT");

        MvcResult read = mvc.perform(get("/api/v1/incidents/" + id)
                        .header(HttpHeaders.AUTHORIZATION, operatorBearer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("LOW", json(read).get("priority").asText());
    }

    @Test
    void theFirstReportArrivingAfterItsDuplicateJoinsTheSameIncident() throws Exception {
        UUID firstReport = UUID.randomUUID();
        MvcResult duplicate = createIncident(UUID.randomUUID(), "POTHOLE", firstReport.toString(), "MEDIUM");
        MvcResult late = createIncident(firstReport, "POTHOLE", null, "MEDIUM");

        assertEquals(201, httpStatus(duplicate));
        assertEquals(200, httpStatus(late));
        assertEquals(json(duplicate).get("id").asText(), json(late).get("id").asText());
        verify(gateway, times(1)).create(any());
    }

    @Test
    void relatedReportsArrivingTogetherCreateOneIncident() throws Exception {
        String cluster = "shared-" + UUID.randomUUID();
        int callers = 6;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (int i = 0; i < callers; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return createIncident(UUID.randomUUID(), "POTHOLE", cluster, "MEDIUM");
            }));
        }
        start.countDown();

        List<MvcResult> results = new ArrayList<>();
        for (Future<MvcResult> f : futures) {
            results.add(f.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();

        long created = results.stream().filter(r -> httpStatus(r) == 201).count();
        long attached = results.stream().filter(r -> httpStatus(r) == 200).count();
        Set<String> incidentIds = results.stream().map(r -> {
            try {
                return json(r).get("id").asText();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).collect(Collectors.toSet());

        assertEquals(1, created);
        assertEquals(callers - 1, attached);
        assertEquals(1, incidentIds.size());
        verify(gateway, times(1)).create(any());
    }
}