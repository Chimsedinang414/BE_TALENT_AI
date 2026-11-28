package com.searchjob.company.adapter.in.web;

import com.searchjob.company.adapter.in.web.dto.request.CreateReportRequest;
import com.searchjob.company.adapter.in.web.dto.response.ApiResponse;
import com.searchjob.company.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.company.application.dto.response.ReportResponse;
import com.searchjob.company.application.port.in.UserReportUseCase;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "User Reports", description = "Endpoints dành cho người dùng gửi báo cáo vi phạm về Tin tuyển dụng và Doanh nghiệp")
@SecurityRequirement(name = "Bearer Authentication")
public class ReportController {

    private final UserReportUseCase reportService;

    public ReportController(UserReportUseCase reportService) {
        this.reportService = reportService;
    }

    @PostMapping("/companies")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Người dùng báo cáo sai phạm của một Doanh nghiệp")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Gửi báo cáo thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu báo cáo không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Đã gửi báo cáo cho công ty này trước đó và đang xử lý",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<ReportResponse> reportCompany(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CreateReportRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(reportService.createReport(userId, ReportTargetType.COMPANY, RequestMapper.command(request), WebMapping.context(servletRequest)));
    }

    @PostMapping("/jobs")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Người dùng báo cáo tin tuyển dụng có dấu hiệu lừa đảo, sai thông tin")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Gửi báo cáo tin tuyển dụng thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Đã gửi báo cáo cho tin này trước đó",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<ReportResponse> reportJob(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CreateReportRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(reportService.createReport(userId, ReportTargetType.JOB, RequestMapper.command(request), WebMapping.context(servletRequest)));
    }

    @GetMapping("/my")
    @Operation(summary = "Người dùng xem danh sách các báo cáo mình đã gửi")
    public ApiResponse<Page<ReportResponse>> getMyReports(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "Số trang (bắt đầu từ 0)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số lượng phần tử mỗi trang") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(WebMapping.page(reportService.getMyReports(userId, page, size)));
    }
}
