package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.usecase.ReportJobUseCase;
import com.searchjob.jobpostingservice.domain.model.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

/** Not gateway-routed. Every operation authenticates the dedicated service credential. */
@RestController
@io.swagger.v3.oas.annotations.Hidden
@RequestMapping("/api/v1/internal/report-jobs")
public class InternalReportJobController {
    private final ReportJobUseCase jobs;
    private final String token;
    public InternalReportJobController(ReportJobUseCase jobs,
            @Value("${jobs.reports.service-token:}") String token) {
        this.jobs = jobs;
        this.token = token;
    }
    public record Decision(@NotNull UUID reportId, @NotNull UUID actorId,
                           @NotNull JobModerationAction action, @NotBlank @Size(min=5, max=500) String reason) {}

    private void authenticate(String supplied) {
        if (token.isBlank() || supplied == null || !MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new JobException(JobException.FailureType.UNAUTHENTICATED, "UNAUTHORIZED", "Invalid service credential");
        }
    }
    @GetMapping("/{id}/snapshot")
    public ReportJobUseCase.Snapshot snapshot(@PathVariable UUID id,
            @RequestHeader(value="X-Report-Service-Token", required=false) String supplied) {
        authenticate(supplied);
        return jobs.snapshot(id);
    }
    @PostMapping("/{id}/moderate")
    public JobModerationLog moderate(@PathVariable UUID id,
            @RequestHeader(value="X-Report-Service-Token", required=false) String supplied,
            @Valid @RequestBody Decision decision) {
        authenticate(supplied);
        return jobs.moderate(id, decision.reportId(), decision.actorId(), decision.action(), decision.reason());
    }
}
