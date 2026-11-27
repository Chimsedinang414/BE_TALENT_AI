package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.JobPostUseCase;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.JobSearchRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.result.JobSummaryResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.result.PublicJobResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
@Tag(name = "Public Job Postings", description = "Endpoints tìm kiếm, lọc và xem thông tin chi tiết tin tuyển dụng công khai")
public class JobPostController {
    private final JobPostUseCase service;

    public JobPostController(JobPostUseCase service) {
        this.service = service;
    }

    @GetMapping
    @Operation(
            summary = "Tìm kiếm và lọc tin tuyển dụng",
            description = "Tìm kiếm tin tuyển dụng đang hoạt động (ACTIVE) theo từ khóa, ngành nghề, kỹ năng, mức lương, hình thức làm việc và địa điểm. Phản hồi tối ưu SLA < 200ms."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách tin tuyển dụng phù hợp phân trang"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Tham số tìm kiếm không hợp lệ")
    })
    public ApiResponse<PageResponse<JobSummaryResponse>> search(@Valid @ModelAttribute JobSearchRequest query) {
        return ApiResponse.success(service.search(query.toApplication()));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Xem chi tiết tin tuyển dụng công khai",
            description = "Lấy toàn bộ thông tin chi tiết của một tin tuyển dụng (mô tả công việc, yêu cầu, đãi ngộ, thông tin công ty tuyển dụng)"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Thông tin chi tiết tin tuyển dụng"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy tin tuyển dụng hoặc tin đã đóng/hết hạn")
    })
    public ApiResponse<PublicJobResponse> detail(
            @Parameter(description = "ID của tin tuyển dụng", required = true) @PathVariable UUID id) {
        return ApiResponse.success(service.getPublic(id));
    }
}
