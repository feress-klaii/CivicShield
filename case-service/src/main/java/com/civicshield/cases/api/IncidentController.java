package com.civicshield.cases.api;

import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.WorkOrderState;
import com.civicshield.cases.error.BadRequestException;
import com.civicshield.cases.error.DuplicateReportTargetNotActiveException;
import com.civicshield.cases.error.DuplicateReportTargetNotFoundException;
import com.civicshield.cases.nearby.NearbyQuery;
import com.civicshield.cases.nearby.NearbyReportsStreamer;
import com.civicshield.cases.security.AuthenticatedPrincipal;
import com.civicshield.cases.security.CorrelationIdFilter;
import com.civicshield.cases.service.CitizenNotificationService;
import com.civicshield.cases.service.CreateResult;
import com.civicshield.cases.service.IncidentService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
public class IncidentController {

    private static final int MAX_RADIUS_METERS = 5000;
    private static final int MAX_RESULTS = 500;

    private final IncidentService service;
    private final NearbyReportsStreamer nearbyStreamer;
    private final CitizenNotificationService notificationService;

    public IncidentController(IncidentService service, NearbyReportsStreamer nearbyStreamer,
                              CitizenNotificationService notificationService) {
        this.service = service;
        this.nearbyStreamer = nearbyStreamer;
        this.notificationService = notificationService;
    }

    @PostMapping("/internal/incidents")
    public ResponseEntity<IncidentResponse> create(@Valid @RequestBody CreateIncidentRequest request,
                                                   @AuthenticationPrincipal AuthenticatedPrincipal caller) {
        CreateResult result = service.createFromReport(request, caller.subject());
        // A new incident gets a Location header. A repeat of the same report returns the existing one with 200.
        ResponseEntity.BodyBuilder response = result.created()
                ? ResponseEntity.created(URI.create("/api/v1/incidents/" + result.incident().getId()))
                : ResponseEntity.ok();
        return response.body(IncidentResponse.from(result.incident()));
    }

    @PostMapping("/internal/reports/duplicate-links")
    public ResponseEntity<Void> linkDuplicateReport(
            @Valid @RequestBody DuplicateReportLinkRequest request) {
        IncidentService.DuplicateLinkResult result = service.linkDuplicateReport(
                request.reportId(), request.reporterUserId(), request.duplicateOfReportId());
        return switch (result) {
            case LINKED -> ResponseEntity.noContent().build();
            case TARGET_NOT_FOUND -> throw new DuplicateReportTargetNotFoundException();
            case TARGET_CLOSED -> throw new DuplicateReportTargetNotActiveException();
        };
    }

    @PostMapping("/internal/reports/statuses")
    public List<ReportStatusResponse> reportStatuses(
            @Valid @RequestBody ReportStatusesRequest request) {
        return service.reportStatuses(request.reportIds());
    }

    @GetMapping("/notifications")
    public List<NotificationResponse> notifications(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedPrincipal caller) {
        UUID userId = UUID.fromString(caller.subject());
        return notificationService.list(userId, unreadOnly, page, size).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @PatchMapping("/notifications/{id}/read")
    public NotificationResponse markNotificationRead(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedPrincipal caller) {
        UUID userId = UUID.fromString(caller.subject());
        return NotificationResponse.from(notificationService.markRead(userId, id));
    }

    @GetMapping("/incidents")
    public List<IncidentResponse> list(@RequestParam(required = false) IncidentStatus status,
                                       @RequestParam(required = false) WorkOrderState workOrderState,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return service.list(status, workOrderState, page, size).stream()
                .map(IncidentResponse::from).toList();
    }

    @GetMapping("/incidents/{id}")
    public IncidentResponse get(@PathVariable UUID id) {
        return IncidentResponse.from(service.get(id));
    }

    @PatchMapping("/incidents/{id}/status")
    public IncidentResponse changeStatus(@PathVariable UUID id,
                                         @Valid @RequestBody ChangeStatusRequest request,
                                         @AuthenticationPrincipal AuthenticatedPrincipal caller) {
        return IncidentResponse.from(
                service.changeStatus(id, request.status(), request.note(), caller.subject()));
    }

    @GetMapping("/incidents/{id}/history")
    public List<StatusChangeResponse> history(@PathVariable UUID id) {
        return service.history(id).stream().map(StatusChangeResponse::from).toList();
    }

    /**
     * Server-Sent Events. Relays the gRPC stream StreamNearbyReports of correlation-service: one "report"
     * event per report found near the incident, then one "done" event. If the stream breaks after the
     * response has started, an "error" event is sent instead, because the status 200 is already out.
     * Problems found before the stream starts are normal JSON errors.
     */
    @GetMapping("/incidents/{id}/nearby-reports")
    public SseEmitter nearbyReports(@PathVariable UUID id,
                                    @RequestParam(defaultValue = "100") int radiusMeters,
                                    @RequestParam(defaultValue = "50") int maxResults,
                                    HttpServletRequest request) {
        if (radiusMeters < 1 || radiusMeters > MAX_RADIUS_METERS) {
            throw new BadRequestException("radiusMeters must be between 1 and " + MAX_RADIUS_METERS);
        }
        if (maxResults < 1 || maxResults > MAX_RESULTS) {
            throw new BadRequestException("maxResults must be between 1 and " + MAX_RESULTS);
        }
        Incident incident = service.get(id);
        Object attribute = request.getAttribute(CorrelationIdFilter.ATTRIBUTE);
        String correlationId = attribute instanceof String s ? s : UUID.randomUUID().toString();
        // The incident's own first report is left out: the operator already has it.
        NearbyQuery query = new NearbyQuery(incident.getLatitude(), incident.getLongitude(),
                radiusMeters, maxResults, incident.getReportId().toString());
        return nearbyStreamer.open(query, correlationId);
    }

    @PostMapping("/incidents/{id}/work-order")
    public IncidentResponse requestWorkOrder(@PathVariable UUID id) {
        return IncidentResponse.from(service.requestWorkOrder(id));
    }

    @PostMapping("/incidents/{id}/work-order/approve")
    public IncidentResponse approveWorkOrder(@PathVariable UUID id,
                                             @AuthenticationPrincipal AuthenticatedPrincipal caller) {
        return IncidentResponse.from(service.approveWorkOrder(id, caller.subject()));
    }
}