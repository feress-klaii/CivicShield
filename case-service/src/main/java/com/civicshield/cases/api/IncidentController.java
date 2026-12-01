package com.civicshield.cases.api;

import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.WorkOrderState;
import com.civicshield.cases.security.AuthenticatedPrincipal;
import com.civicshield.cases.service.CreateResult;
import com.civicshield.cases.service.IncidentService;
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

@RestController
@RequestMapping("/api/v1")
public class IncidentController {

    private final IncidentService service;

    public IncidentController(IncidentService service) {
        this.service = service;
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