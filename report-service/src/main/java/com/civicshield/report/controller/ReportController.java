package com.civicshield.report.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.civicshield.report.dto.CreateReportRequest;
import com.civicshield.report.dto.ReportResponse;
import com.civicshield.report.entity.Report;
import com.civicshield.report.exception.BadRequestException;
import com.civicshield.report.logging.CorrelationIdFilter;
import com.civicshield.report.security.AuthenticatedUser;
import com.civicshield.report.service.ReportService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping
    public ResponseEntity<ReportResponse> create(
            @Valid @RequestBody CreateReportRequest request,
            @AuthenticationPrincipal AuthenticatedUser user,
            HttpServletRequest http) {
        Report saved = reportService.create(user, request, CorrelationIdFilter.current(http));
        return ResponseEntity
                .created(URI.create("/api/v1/reports/" + saved.getId()))
                .body(ReportResponse.from(saved));
    }

    @GetMapping
    public List<ReportResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        if (page < 0) {
            throw new BadRequestException("page must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new BadRequestException("size must be between 1 and 100");
        }
        return reportService.list(user, page, size).stream().map(ReportResponse::from).toList();
    }

    @GetMapping("/{id}")
    public ReportResponse get(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        return ReportResponse.from(reportService.get(user, id));
    }
}