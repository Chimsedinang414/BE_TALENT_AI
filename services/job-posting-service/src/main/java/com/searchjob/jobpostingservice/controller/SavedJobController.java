package com.searchjob.jobpostingservice.controller;

import com.searchjob.jobpostingservice.dto.request.SavedJobRequest;
import com.searchjob.jobpostingservice.dto.response.*;
import com.searchjob.jobpostingservice.service.SavedJobService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/saved-jobs")
public class SavedJobController {
    private final SavedJobService service;
    public SavedJobController(SavedJobService service) { this.service = service; }
    @GetMapping
    ApiResponse<PageResponse<SavedJobService.SavedItem>> list(@AuthenticationPrincipal UUID userId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(userId, page, size));
    }
    @PostMapping
    ApiResponse<SavedJobService.SavedResult> save(@AuthenticationPrincipal UUID userId, @Valid @RequestBody SavedJobRequest request) {
        return ApiResponse.success(service.save(userId, request.jobPostId()));
    }
    @DeleteMapping
    ResponseEntity<Void> remove(@AuthenticationPrincipal UUID userId, @RequestParam UUID jobPostId) {
        service.remove(userId, jobPostId);
        return ResponseEntity.noContent().build();
    }
}
