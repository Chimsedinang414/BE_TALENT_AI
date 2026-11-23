package com.searchjob.company.controller;

import com.searchjob.company.dto.request.IndustryUpsertRequest;
import com.searchjob.company.dto.response.ApiResponse;
import com.searchjob.company.dto.response.ErrorResponse;
import com.searchjob.company.dto.response.IndustryResponse;
import com.searchjob.company.service.IndustryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/industries")
@Tag(name = "Admin Industry Management", description = "Endpoints quản trị CRUD ngành nghề kinh doanh dành cho Admin")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminIndustryController {

    private final IndustryService industryService;

    public AdminIndustryController(IndustryService industryService) {
        this.industryService = industryService;
    }

    @GetMapping
    @Operation(summary = "Admin lấy danh sách toàn bộ ngành nghề kèm thống kê số lượng công ty")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách ngành nghề thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<List<IndustryResponse>> listAll() {
        return ApiResponse.success(industryService.listAll());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Admin xem chi tiết một ngành nghề theo ID")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Chi tiết ngành nghề"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy ngành nghề",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<IndustryResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(industryService.getById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Admin tạo mới một ngành nghề kinh doanh")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Tạo ngành nghề thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Tên ngành nghề đã tồn tại",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<IndustryResponse> create(
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody IndustryUpsertRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(industryService.create(request, adminId, servletRequest));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Admin cập nhật thông tin ngành nghề kinh doanh")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật ngành nghề thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy ngành nghề",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Tên ngành nghề bị trùng lặp",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<IndustryResponse> update(
            @PathVariable Long id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody IndustryUpsertRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(industryService.update(id, request, adminId, servletRequest));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Admin xóa ngành nghề (chỉ khi không có công ty nào đang liên kết)")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Xóa ngành nghề thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy ngành nghề",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Không thể xóa vì đang có công ty liên kết",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<Void> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal UUID adminId,
            HttpServletRequest servletRequest) {
        industryService.delete(id, adminId, servletRequest);
        return ApiResponse.success(null);
    }
}
