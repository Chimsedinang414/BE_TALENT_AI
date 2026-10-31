package com.searchjob.jobpostingservice.controller;

import com.searchjob.jobpostingservice.dto.response.*;
import com.searchjob.jobpostingservice.service.CatalogService;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private final CatalogService service;
    public CatalogController(CatalogService service) { this.service = service; }
    @GetMapping("/job-categories")
    ApiResponse<List<CatalogService.CategoryResponse>> categories() { return ApiResponse.success(service.categories()); }
    @GetMapping("/skills")
    ApiResponse<PageResponse<CatalogService.SkillResponse>> skills(@RequestParam(defaultValue = "") @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.skills(q, page, size));
    }
}
