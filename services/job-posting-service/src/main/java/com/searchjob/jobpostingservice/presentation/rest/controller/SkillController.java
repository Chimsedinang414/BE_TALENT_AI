package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.SkillUseCase;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.SkillUpsertRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.service.CatalogService.SkillResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/skills")
@Tag(name = "Job Catalog & Skills", description = "Endpoints tra cứu và quản trị danh mục kỹ năng chuyên môn")
public class SkillController {
    private final SkillUseCase service;

    public SkillController(SkillUseCase service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết một kỹ năng theo ID")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Thông tin kỹ năng"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy kỹ năng")
    })
    public ApiResponse<SkillResponse> get(
            @Parameter(description = "ID của kỹ năng", required = true) @PathVariable @Positive Long id) {
        return ApiResponse.success(service.get(id));
    }

    @PostMapping
    @Operation(summary = "Tạo mới kỹ năng chuyên môn (Admin)",
            security = @SecurityRequirement(name = "Bearer Authentication"))
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Tạo kỹ năng thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Tên kỹ năng không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN")
    })
    public ResponseEntity<ApiResponse<SkillResponse>> create(@Valid @RequestBody SkillUpsertRequest request) {
        var skill = service.create(request.toApplication());
        return ResponseEntity.created(URI.create("/api/v1/skills/" + skill.skillId()))
                .body(new ApiResponse<>(201, "Created", skill));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Cập nhật tên kỹ năng chuyên môn (Admin)",
            security = @SecurityRequirement(name = "Bearer Authentication"))
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật kỹ năng thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy kỹ năng")
    })
    public ApiResponse<SkillResponse> update(
            @Parameter(description = "ID của kỹ năng", required = true) @PathVariable @Positive Long id,
            @Valid @RequestBody SkillUpsertRequest request) {
        return ApiResponse.success(service.update(id, request.toApplication()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa kỹ năng chuyên môn (Admin)",
            security = @SecurityRequirement(name = "Bearer Authentication"))
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Xóa kỹ năng thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy kỹ năng")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "ID của kỹ năng", required = true) @PathVariable @Positive Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
