package com.searchjob.subscription.controller;

import com.searchjob.subscription.dto.response.ErrorResponse;
import com.searchjob.subscription.dto.response.PlanResponse;
import com.searchjob.subscription.service.PlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/plans")
@Tag(name = "Plans", description = "Endpoints xem danh mục và cấu hình các gói dịch vụ tuyển dụng")
public class PlanController {

    private final PlanService planService;

    public PlanController(PlanService planService) {
        this.planService = planService;
    }

    @GetMapping
    @Operation(summary = "Lấy danh sách các gói dịch vụ đang hoạt động")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách gói dịch vụ thành công",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = PlanResponse.class))))
    })
    public ResponseEntity<List<PlanResponse>> getAllPlans() {
        return ResponseEntity.ok(planService.getAllActivePlans());
    }

    @GetMapping("/{code}")
    @Operation(summary = "Lấy chi tiết gói dịch vụ theo mã code (FREE, BASIC, PRO...)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Chi tiết gói dịch vụ",
                    content = @Content(schema = @Schema(implementation = PlanResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy mã gói",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<PlanResponse> getPlanByCode(
            @Parameter(description = "Mã gói dịch vụ (ví dụ: FREE, BASIC, PRO)", example = "BASIC")
            @PathVariable String code) {
        return ResponseEntity.ok(planService.getPlanByCode(code));
    }
}

