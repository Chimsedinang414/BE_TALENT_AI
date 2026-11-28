package com.searchjob.subscription.adapter.in.web;

import com.searchjob.subscription.domain.model.PlanSummary;
import com.searchjob.subscription.domain.port.in.PlanUseCase;
import com.searchjob.subscription.dto.response.PlanResponse;
import com.searchjob.subscription.exception.PlanNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Inbound web adapter for Plan use cases.
 * Replaces legacy {@link com.searchjob.subscription.controller.PlanController}.
 */
@RestController
@RequestMapping("/api/v1/plans")
@Tag(name = "Plans", description = "Endpoints xem danh mục và cấu hình các gói dịch vụ tuyển dụng")
public class PlanWebAdapter {

    private final PlanUseCase planUseCase;

    public PlanWebAdapter(PlanUseCase planUseCase) {
        this.planUseCase = planUseCase;
    }

    @GetMapping
    @Operation(summary = "Lấy danh sách các gói dịch vụ đang hoạt động")
    public ResponseEntity<List<PlanResponse>> getAllPlans() {
        List<PlanResponse> plans = planUseCase.getAllActivePlans().stream()
                .map(this::toResponse)
                .toList();
        return ResponseEntity.ok(plans);
    }

    @GetMapping("/{code}")
    @Operation(summary = "Lấy chi tiết gói dịch vụ theo mã code (FREE, BASIC, PRO...)")
    public ResponseEntity<PlanResponse> getPlanByCode(@PathVariable String code) {
        return ResponseEntity.ok(toResponse(planUseCase.getPlanByCode(code)));
    }

    private PlanResponse toResponse(PlanSummary plan) {
        return PlanResponse.from(plan);
    }
}
