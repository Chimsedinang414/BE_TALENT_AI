package com.searchjob.company.adapter.in.web;

import com.searchjob.company.adapter.in.web.dto.response.ApiResponse;
import com.searchjob.company.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.company.application.dto.response.AuditLogResponse;
import com.searchjob.company.application.port.in.AuditLogUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@Tag(name = "Admin Audit Logs", description = "Endpoints xem và tra cứu nhật ký thao tác, chỉnh sửa hệ thống dành cho Admin")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminAuditLogController {

    private final AuditLogUseCase auditLogService;

    public AdminAuditLogController(AuditLogUseCase auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(
            summary = "Tra cứu nhật ký chỉnh sửa log hệ thống (Admin)",
            description = "Lấy danh sách audit log phân trang, có thể lọc theo loại tài nguyên (resourceType), mã người thực hiện (actorId), hành động (action)"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy danh sách log thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<Page<AuditLogResponse>> getLogs(
            @Parameter(description = "Loại tài nguyên: COMPANY, INDUSTRY, DOCUMENT, REPORT, etc.")
            @RequestParam(required = false) String resourceType,
            @Parameter(description = "ID người thực hiện thao tác")
            @RequestParam(required = false) UUID actorId,
            @Parameter(description = "Tên hành động: CREATE, UPDATE, DELETE, VERIFY, etc.")
            @RequestParam(required = false) String action,
            @Parameter(description = "Số trang (bắt đầu từ 0)")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số lượng phần tử mỗi trang")
            @RequestParam(defaultValue = "20") int size
    ) {
        return ApiResponse.success(WebMapping.page(auditLogService.getLogs(resourceType, actorId, action, page, size)));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Xem chi tiết một bản ghi nhật ký hệ thống",
            description = "Trả về chi tiết thay đổi (oldValue, newValue) cùng IP và user-agent"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy chi tiết log thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy bản ghi log",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<AuditLogResponse> getById(@PathVariable UUID id) {
        return ApiResponse.success(auditLogService.getById(id));
    }
}
