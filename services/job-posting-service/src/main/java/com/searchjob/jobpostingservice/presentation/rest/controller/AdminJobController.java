package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.result.AdminJobDetailResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.usecase.AdminJobUseCase;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.AdminJobApproveRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.AdminJobReasonRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/jobs")
@Tag(name = "Admin Job Moderation", description = "Endpoints quản lý và kiểm duyệt tin tuyển dụng dành cho Admin")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminJobController {

    private final AdminJobUseCase service;

    public AdminJobController(AdminJobUseCase service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Danh sách tin tuyển dụng dành cho Admin (mọi trạng thái, tìm kiếm, lọc, phân trang)")
    public ApiResponse<PageResponse<AdminJobDetailResponse>> listJobs(
            @Parameter(description = "Tìm theo tiêu đề tin") @RequestParam(required = false) String q,
            @Parameter(description = "Lọc theo công ty") @RequestParam(required = false) UUID companyId,
            @Parameter(description = "DRAFT, PENDING_REVIEW, ACTIVE, REJECTED, PAUSED, CLOSED, EXPIRED, HIDDEN")
            @RequestParam(required = false) PostStatus status,
            @Parameter(description = "true để gồm tin đã xóa mềm") @RequestParam(defaultValue = "false") boolean includeDeleted,
            @Parameter(description = "Trang, bắt đầu từ 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số phần tử mỗi trang") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sắp xếp, mặc định createdAt,desc") @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return ApiResponse.success(service.listJobs(q, companyId, status, includeDeleted, page, size, sort));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Chi tiết tin tuyển dụng dành cho Admin (kể cả tin không công khai hoặc đã xóa mềm)")
    public ApiResponse<AdminJobDetailResponse> getJobDetail(@PathVariable UUID id) {
        return ApiResponse.success(service.getJobDetail(id));
    }

    @PatchMapping("/{id}/approve")
    @Operation(summary = "Duyệt tin tuyển dụng đang ở trạng thái PENDING_REVIEW")
    public ApiResponse<AdminJobDetailResponse> approveJob(
            @Parameter(description = "ID tin tuyển dụng") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody(required = false) AdminJobApproveRequest request) {
        String note = request == null ? null : request.reason();
        return ApiResponse.success(service.approveJob(id, adminId, note));
    }

    @PatchMapping("/{id}/reject")
    @Operation(summary = "Từ chối tin tuyển dụng đang ở trạng thái PENDING_REVIEW kèm lý do")
    public ApiResponse<AdminJobDetailResponse> rejectJob(
            @Parameter(description = "ID tin tuyển dụng") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody AdminJobReasonRequest request) {
        return ApiResponse.success(service.rejectJob(id, adminId, request.reason()));
    }

    @PatchMapping("/{id}/hide")
    @Operation(summary = "Ẩn/khóa tin tuyển dụng kèm lý do và ngăn hiển thị công khai")
    public ApiResponse<AdminJobDetailResponse> hideJob(
            @Parameter(description = "ID tin tuyển dụng") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody AdminJobReasonRequest request) {
        return ApiResponse.success(service.hideJob(id, adminId, request.reason()));
    }

    @PatchMapping("/{id}/unhide")
    @Operation(summary = "Mở ẩn tin tuyển dụng đang bị HIDDEN về trạng thái PAUSED")
    public ApiResponse<AdminJobDetailResponse> unhideJob(
            @Parameter(description = "ID tin tuyển dụng") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody AdminJobReasonRequest request) {
        return ApiResponse.success(service.unhideJob(id, adminId, request.reason()));
    }

    @PostMapping("/{id}/soft-delete")
    @Operation(summary = "Xóa mềm tin tuyển dụng kèm lý do và giữ lại dữ liệu làm bằng chứng")
    public ApiResponse<AdminJobDetailResponse> softDeleteJob(
            @Parameter(description = "ID tin tuyển dụng") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody AdminJobReasonRequest request) {
        return ApiResponse.success(service.softDeleteJob(id, adminId, request.reason()));
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Lịch sử kiểm duyệt và xử lý tin tuyển dụng")
    public ApiResponse<PageResponse<JobModerationLog>> getJobHistory(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.getJobHistory(id, page, size));
    }
}
