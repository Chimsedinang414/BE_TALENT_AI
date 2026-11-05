package com.searchjob.jobpostingservice.controller;

import com.searchjob.jobpostingservice.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.service.JobLocationService;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/job-locations")
public class JobLocationController {
    private final JobLocationService service;
    public JobLocationController(JobLocationService service) { this.service = service; }
    @GetMapping
    ApiResponse<List<JobLocationService.LocationResponse>> list(@RequestParam(required = false) @Positive Long parentId) {
        return ApiResponse.success(service.children(parentId));
    }
}
