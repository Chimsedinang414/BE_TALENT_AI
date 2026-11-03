package com.searchjob.jobpostingservice.controller;

import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.dto.request.JobPostCreationRequest;
import com.searchjob.jobpostingservice.dto.response.JobPostResponse;
import com.searchjob.jobpostingservice.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.dto.request.*;
import com.searchjob.jobpostingservice.dto.response.PageResponse;
import com.searchjob.jobpostingservice.entity.PostStatus;
import jakarta.validation.constraints.PositiveOrZero;
import com.searchjob.jobpostingservice.service.JobPostService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruiter/jobs")
public class RecruiterJobController {
    private final JobPostService service;
    private final CompanyClient companies;

    public RecruiterJobController(JobPostService service, CompanyClient companies) {
        this.service = service;
        this.companies = companies;
    }

    @PostMapping
    ResponseEntity<ApiResponse<JobPostResponse>> create(@AuthenticationPrincipal UUID userId,
            @RequestHeader("Authorization") String authorization, @Valid @RequestBody JobPostCreationRequest request) {
        // Resolve ownership over HTTP before opening the database transaction.
        var company = companies.getOwn(authorization);
        var job = service.createDraft(userId, company, request);
        return ResponseEntity.created(URI.create("/api/v1/recruiter/jobs/" + job.jobPostId()))
                .body(new ApiResponse<>(201, "Created", job));
    }

    @GetMapping
    ApiResponse<PageResponse<JobPostResponse>> list(@RequestHeader("Authorization") String authorization,
            @RequestParam(required = false) PostStatus status, @Valid @ModelAttribute JobSearchRequest query) {
        return new ApiResponse<>(200, "Success", service.listOwn(companies.getOwn(authorization).id(), status, query));
    }
    @GetMapping("/{id}")
    ApiResponse<JobPostResponse> detail(@PathVariable UUID id, @RequestHeader("Authorization") String authorization) {
        return new ApiResponse<>(200, "Success", service.getOwn(id, companies.getOwn(authorization).id()));
    }
    @PutMapping("/{id}")
    ApiResponse<JobPostResponse> update(@PathVariable UUID id, @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody JobPostUpdateRequest request) {
        return new ApiResponse<>(200, "Success", service.update(id, companies.getOwn(authorization), request));
    }
    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID id, @RequestHeader("Authorization") String authorization,
            @RequestParam @PositiveOrZero long version) {
        service.delete(id, companies.getOwn(authorization).id(), version);
        return ResponseEntity.noContent().build();
    }
    @PostMapping({"/{id}/publish", "/{id}/pause", "/{id}/resume", "/{id}/close"})
    ApiResponse<JobPostResponse> command(@PathVariable UUID id, @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody JobCommandRequest request, jakarta.servlet.http.HttpServletRequest httpRequest) {
        String path = httpRequest.getRequestURI();
        String command = path.substring(path.lastIndexOf('/') + 1);
        return new ApiResponse<>(200, "Success", service.command(id, companies.getOwn(authorization), command, request));
    }
}
