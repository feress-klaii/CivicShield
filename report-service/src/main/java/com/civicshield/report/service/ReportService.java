package com.civicshield.report.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import com.civicshield.report.dto.CreateReportRequest;
import com.civicshield.report.entity.Report;
import com.civicshield.report.exception.ReportNotFoundException;
import com.civicshield.report.repository.ReportRepository;
import com.civicshield.report.security.AuthenticatedUser;

@Service
public class ReportService {

    private final ReportRepository repository;

    public ReportService(ReportRepository repository) {
        this.repository = repository;
    }

    public Report create(AuthenticatedUser user, CreateReportRequest request) {
        Report report = new Report(
                UUID.randomUUID(),
                user.userId().toString(),
                request.category(),
                request.description().trim(),
                request.latitude(),
                request.longitude(),
                Instant.now());

        // The gRPC duplicate and abuse checks are not wired yet, so the report
        // is honestly marked as unchecked. The gRPC step replaces this.
        report.setFlags("UNCHECKED");
        return repository.save(report);
    }

    /** Staff see every report, anyone else only their own. */
    public List<Report> list(AuthenticatedUser user, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Report> result = isStaff(user)
                ? repository.findAll(pageable)
                : repository.findByUserId(user.userId().toString(), pageable);
        return result.getContent();
    }

    public Report get(AuthenticatedUser user, UUID id) {
        Report report = repository.findById(id).orElseThrow(ReportNotFoundException::new);
        if (!isStaff(user) && !report.getUserId().equals(user.userId().toString())) {
            throw new AccessDeniedException("Report belongs to another user");
        }
        return report;
    }

    private static boolean isStaff(AuthenticatedUser user) {
        return "OPERATOR".equals(user.role()) || "ADMIN".equals(user.role());
    }
}