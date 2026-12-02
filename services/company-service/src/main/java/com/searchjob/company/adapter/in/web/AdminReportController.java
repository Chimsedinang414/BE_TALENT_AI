package com.searchjob.company.adapter.in.web;

import com.searchjob.company.adapter.in.web.dto.request.ReportResolutionRequest;
import com.searchjob.company.adapter.in.web.dto.response.ApiResponse;
import com.searchjob.company.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.company.application.dto.response.ReportResponse;
import com.searchjob.company.application.port.in.UserReportUseCase;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/reports")
@Tag(name = "Admin Report Moderation", description = "Endpoints dành cho Admin thẩm định, xử lý các báo cáo vi phạm của người dùng về Tin tuyển dụng và Doanh nghiệp")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminReportController {

    private final UserReportUseCase reportService;

    public AdminReportController(UserReportUseCase reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @Operation(summary = "Admin tra cứu danh sách báo cáo vi phạm (lọc theo loại JOB/COMPANY, trạng thái, phân trang)")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách báo cáo thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<Page<ReportResponse>> listReports(
            @Parameter(description = "Loại đối tượng bị báo cáo (JOB hoặc COMPANY)")
            @RequestParam(required = false) ReportTargetType targetType,
            @Parameter(description = "Trạng thái báo cáo (PENDING, INVESTIGATING, RESOLVED, DISMISSED)")
            @RequestParam(required = false) ReportStatus status,
            @Parameter(description = "Số trang (bắt đầu từ 0)")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số lượng phần tử mỗi trang")
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(WebMapping.page(reportService.listReportsForAdmin(targetType, status, page, size)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Admin xem chi tiết một báo cáo vi phạm")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Chi tiết báo cáo"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy báo cáo",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<ReportResponse> getById(@PathVariable UUID id) {
        return ApiResponse.success(reportService.getReportById(id));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Admin kết luận báo cáo và xử lý tin liên kết",
            description = "RESOLVED cho JOB bắt buộc action HIDE/SOFT_DELETE và reason. Chỉ hoàn tất sau khi job-service xác nhận; lỗi giữ INVESTIGATING cùng kết luận để thử lại. DISMISSED không thay đổi tin.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Xử lý báo cáo thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy báo cáo",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<ReportResponse> resolveReport(
            @PathVariable UUID id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody ReportResolutionRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(reportService.resolveReport(id, adminId, RequestMapper.command(request), WebMapping.context(servletRequest)));
    }
}
