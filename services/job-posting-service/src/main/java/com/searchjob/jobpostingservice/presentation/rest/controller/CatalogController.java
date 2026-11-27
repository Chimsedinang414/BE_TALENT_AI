package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.CatalogUseCase;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Job Catalog & Skills", description = "Endpoints tra cứu danh mục ngành nghề và tìm kiếm gợi ý kỹ năng")
public class CatalogController {
    private final CatalogUseCase service;

    public CatalogController(CatalogUseCase service) {
        this.service = service;
    }

    @GetMapping({"/job-categories", "/jobs/categories"})
    @Operation(summary = "Lấy danh mục nhóm ngành nghề tuyển dụng", description = "Trả về toàn bộ danh sách nhóm công việc (IT, Marketing, Sales...)")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách nhóm ngành nghề")
    })
    public ApiResponse<List<CatalogService.CategoryResponse>> categories() {
        return ApiResponse.success(service.categories());
    }

    @GetMapping("/skills")
    @Operation(summary = "Tìm kiếm danh mục kỹ năng chuyên môn", description = "Tìm kiếm kỹ năng theo từ khóa có phân trang")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách kỹ năng phân trang")
    })
    public ApiResponse<PageResponse<CatalogService.SkillResponse>> skills(
            @Parameter(description = "Từ khóa tìm kiếm tên kỹ năng (vd: Java, React...)")
            @RequestParam(defaultValue = "") @Size(max = 100) String q,
            @Parameter(description = "Số trang (bắt đầu từ 0)")
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
            @Parameter(description = "Số lượng phần tử mỗi trang")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.skills(q, page, size));
    }
}
