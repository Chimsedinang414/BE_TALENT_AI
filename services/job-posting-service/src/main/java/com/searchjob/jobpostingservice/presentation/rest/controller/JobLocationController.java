package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.JobLocationUseCase;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.service.JobLocationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/job-locations")
@Tag(name = "Job Catalog & Skills", description = "Endpoints tra cứu danh mục ngành nghề, địa điểm làm việc và kỹ năng")
public class JobLocationController {
    private final JobLocationUseCase service;
    public JobLocationController(JobLocationUseCase service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Lấy danh sách địa điểm làm việc",
            description = "Trả về danh sách tỉnh/thành phố hoặc quận/huyện trực thuộc parentId (nếu truyền)")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách địa điểm làm việc"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Tham số parentId không hợp lệ")
    })
    public ApiResponse<List<JobLocationService.LocationResponse>> list(
            @Parameter(description = "ID địa điểm cha để lọc danh sách con (bỏ trống để lấy cấp cao nhất)")
            @RequestParam(required = false) @Positive Long parentId) {
        return ApiResponse.success(service.children(parentId));
    }
}
