package com.searchjob.jobpostingservice.controller;

import com.searchjob.jobpostingservice.dto.request.JobSearchRequest;
import com.searchjob.jobpostingservice.dto.response.*;
import com.searchjob.jobpostingservice.service.JobPostService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
public class JobPostController {
    private final JobPostService service;
    public JobPostController(JobPostService service) { this.service = service; }
    @GetMapping
    ApiResponse<PageResponse<JobSummaryResponse>> search(@Valid @ModelAttribute JobSearchRequest query) {
        return ApiResponse.success(service.search(query));
    }
    @GetMapping("/{id}")
    ApiResponse<PublicJobResponse> detail(@PathVariable UUID id) { return ApiResponse.success(service.getPublic(id)); }
}
