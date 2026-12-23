package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.JobCommandUseCase;
import com.searchjob.jobpostingservice.application.usecase.JobReadUseCase;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.JobCommandRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.JobPostCreationRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.JobPostUpdateRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.JobSearchRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.result.JobPostResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruiter/jobs")
@Tag(name = "Recruiter Job Postings", description = "Endpoints quản lý và điều khiển vòng đời tin tuyển dụng dành cho nhà tuyển dụng")
public class RecruiterJobController {
    private final JobCommandUseCase service;
    private final JobReadUseCase queries;
    private final CompanyPort companies;

    public RecruiterJobController(JobCommandUseCase service, JobReadUseCase queries, CompanyPort companies) {
        this.service = service;
        this.queries = queries;
        this.companies = companies;
    }

    @PostMapping
    @Operation(
            summary = "Tạo mới tin tuyển dụng (bản nháp)",
            description = "Tạo tin tuyển dụng ở trạng thái DRAFT. Yêu cầu quyền ROLE_RECRUITER và quyền job_post:create",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Tạo bản nháp tin tuyển dụng thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu tạo tin không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền tạo tin tuyển dụng")
    })
    public ResponseEntity<ApiResponse<JobPostResponse>> create(
            @AuthenticationPrincipal UUID userId,
            @Parameter(hidden = true) @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody JobPostCreationRequest request) {
        // Resolve ownership over HTTP before opening the database transaction.
        var company = companies.getOwn(authorization);
        var job = service.createDraft(userId, company, request.toApplication());
        return ResponseEntity.created(URI.create("/api/v1/recruiter/jobs/" + job.jobPostId()))
                .body(new ApiResponse<>(201, "Created", job));
    }

    @GetMapping
    @Operation(
            summary = "Xem danh sách tin tuyển dụng của công ty",
            description = "Lấy danh sách các tin tuyển dụng thuộc sở hữu của công ty người dùng đang quản lý, có lọc theo trạng thái",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách tin tuyển dụng phân trang"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền truy cập")
    })
    public ApiResponse<PageResponse<JobPostResponse>> list(
            @Parameter(hidden = true) @RequestHeader("Authorization") String authorization,
            @Parameter(description = "Lọc theo trạng thái (DRAFT, ACTIVE, PAUSED, CLOSED, EXPIRED)")
            @RequestParam(required = false) PostStatus status,
            @Valid @ModelAttribute JobSearchRequest query) {
        return new ApiResponse<>(200, "Success", queries.listOwn(companies.getOwn(authorization).id(), status, query.toApplication()));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Xem chi tiết tin tuyển dụng của công ty",
            description = "Lấy chi tiết tin tuyển dụng bao gồm trạng thái kiểm duyệt, số lượt xem, phiên bản",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Thông tin chi tiết tin tuyển dụng"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền hoặc tin không thuộc công ty"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy tin tuyển dụng")
    })
    public ApiResponse<JobPostResponse> detail(
            @Parameter(description = "ID của tin tuyển dụng", required = true) @PathVariable UUID id,
            @Parameter(hidden = true) @RequestHeader("Authorization") String authorization) {
        return new ApiResponse<>(200, "Success", queries.getOwn(id, companies.getOwn(authorization).id()));
    }

    @PutMapping("/{id}")
    @Operation(
            summary = "Cập nhật nội dung tin tuyển dụng",
            description = "Cập nhật tiêu đề, mô tả, yêu cầu, đãi ngộ, mức lương, kỹ năng yêu cầu",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu cập nhật không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền chỉnh sửa"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy tin tuyển dụng")
    })
    public ApiResponse<JobPostResponse> update(
            @Parameter(description = "ID của tin tuyển dụng", required = true) @PathVariable UUID id,
            @Parameter(hidden = true) @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody JobPostUpdateRequest request) {
        return new ApiResponse<>(200, "Success", service.update(id, companies.getOwn(authorization), request.toApplication()));
    }

    @DeleteMapping("/{id}")
    @Operation(
            summary = "Xóa tin tuyển dụng",
            description = "Xóa mềm hoặc loại bỏ tin tuyển dụng khỏi hệ thống dựa theo phiên bản kiểm soát optimistic lock",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Xóa thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền xóa"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy tin tuyển dụng"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Xung đột phiên bản (Optimistic lock conflict)")
    })
    public ResponseEntity<Void> delete(
            @Parameter(description = "ID của tin tuyển dụng", required = true) @PathVariable UUID id,
            @Parameter(hidden = true) @RequestHeader("Authorization") String authorization,
            @Parameter(description = "Phiên bản hiện tại của tin tuyển dụng (version)", required = true)
            @RequestParam @PositiveOrZero long version) {
        service.delete(id, companies.getOwn(authorization).id(), version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping({"/{id}/publish", "/{id}/pause", "/{id}/resume", "/{id}/close"})
    @Operation(
            summary = "Điều khiển trạng thái vòng đời tin tuyển dụng",
            description = "Thực hiện chuyển đổi trạng thái tin tuyển dụng: publish (công khai ngay tin hợp lệ của doanh nghiệp đã xác minh, không chờ Admin duyệt; hỗ trợ DRAFT, REJECTED và PENDING_REVIEW cũ; chỉ lần công khai đầu tiên tiêu thụ quota MAX_POSTS), pause (tạm dừng nhận hồ sơ), resume (mở lại tin mà không tiêu thụ quota lần nữa), close (đóng tin vĩnh viễn)",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Chuyển trạng thái thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Hành động hoặc chuyển trạng thái không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Không có quyền cập nhật hoặc đã hết quota đăng tin"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy tin tuyển dụng")
    })
    public ApiResponse<JobPostResponse> command(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "ID của tin tuyển dụng", required = true) @PathVariable UUID id,
            @Parameter(hidden = true) @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody JobCommandRequest request,
            HttpServletRequest httpRequest) {
        String path = httpRequest.getRequestURI();
        String command = path.substring(path.lastIndexOf('/') + 1);
        return new ApiResponse<>(200, "Success", service.command(userId, id, companies.getOwn(authorization), command, request.toApplication()));
    }
}
