package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.JobCategoryUseCase;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.application.result.AdminJobCategoryResponse;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/admin/job-categories")
@Tag(name = "Admin Job Categories", description = "Manage job positions with an optional company industry parent")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminJobCategoryController {
    private final JobCategoryUseCase service;

    public AdminJobCategoryController(JobCategoryUseCase service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Search job positions, including disabled positions")
    public ApiResponse<PageResponse<AdminJobCategoryResponse>> list(
            @RequestParam(defaultValue = "") @Size(max = 100) String q,
            @RequestParam(required = false) @Positive Long industryId,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(q, industryId, isActive, page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a job position")
    public ApiResponse<AdminJobCategoryResponse> get(@PathVariable @Positive Long id) {
        return ApiResponse.success(service.get(id));
    }

    @PostMapping
    @Operation(summary = "Create a job position; industryId is optional")
    public ResponseEntity<ApiResponse<AdminJobCategoryResponse>> create(@Valid @RequestBody JobCategoryUpsertRequest request) {
        var result = service.create(request.toApplication());
        return ResponseEntity.created(URI.create("/api/v1/admin/job-categories/" + result.categoryId()))
                .body(new ApiResponse<>(201, "Created", result));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a job position; null industryId removes its parent")
    public ApiResponse<AdminJobCategoryResponse> update(@PathVariable @Positive Long id,
                                                       @Valid @RequestBody JobCategoryUpsertRequest request) {
        return ApiResponse.success(service.update(id, request.toApplication()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a job position that is not referenced by any job")
    public ResponseEntity<Void> delete(@PathVariable @Positive Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
