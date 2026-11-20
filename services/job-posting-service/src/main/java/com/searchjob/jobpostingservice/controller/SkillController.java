package com.searchjob.jobpostingservice.controller;

import com.searchjob.jobpostingservice.dto.request.SkillUpsertRequest;
import com.searchjob.jobpostingservice.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.service.CatalogService.SkillResponse;
import com.searchjob.jobpostingservice.service.SkillService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/skills")
public class SkillController {
    private final SkillService service;

    public SkillController(SkillService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ApiResponse<SkillResponse> get(@PathVariable @Positive Long id) {
        return ApiResponse.success(service.get(id));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SkillResponse>> create(@Valid @RequestBody SkillUpsertRequest request) {
        var skill = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/skills/" + skill.skillId()))
                .body(new ApiResponse<>(201, "Created", skill));
    }

    @PutMapping("/{id}")
    public ApiResponse<SkillResponse> update(@PathVariable @Positive Long id,
                                           @Valid @RequestBody SkillUpsertRequest request) {
        return ApiResponse.success(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable @Positive Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
