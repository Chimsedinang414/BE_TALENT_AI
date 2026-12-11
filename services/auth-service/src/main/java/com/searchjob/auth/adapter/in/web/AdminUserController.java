package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.adapter.in.web.dto.request.AdminReasonRequest;
import com.searchjob.auth.adapter.in.web.dto.request.UpdateUserRolesRequest;
import com.searchjob.auth.adapter.in.web.dto.response.AdminPageResponse;
import com.searchjob.auth.adapter.in.web.dto.response.AdminUserDetailResponse;
import com.searchjob.auth.adapter.in.web.dto.response.AdminUserSummaryResponse;
import com.searchjob.auth.adapter.in.web.dto.response.ApiResult;
import com.searchjob.auth.adapter.in.web.dto.response.LockUserResponse;
import com.searchjob.auth.adapter.in.web.dto.response.UserActionLogResponse;
import com.searchjob.auth.application.port.in.AdminUserDetailResult;
import com.searchjob.auth.application.port.in.AdminUserSearchQuery;
import com.searchjob.auth.application.port.in.AdminUserUseCases;
import com.searchjob.auth.application.port.in.LockUserResult;
import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;
import com.searchjob.auth.domain.model.UserStatus;
import com.searchjob.auth.security.userdetails.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Inbound REST adapter exposing administrative user management endpoints. */
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin User Management", description = "Endpoints quản trị tài khoản người dùng dành cho Admin")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminUserController {

    private final AdminUserUseCases adminUserUseCases;

    public AdminUserController(AdminUserUseCases adminUserUseCases) {
        this.adminUserUseCases = adminUserUseCases;
    }

    @GetMapping
    @Operation(summary = "Danh sách người dùng (tìm kiếm, lọc, phân trang)")
    public ResponseEntity<ApiResult<AdminPageResponse<AdminUserSummaryResponse>>> listUsers(
            @Parameter(description = "Tìm theo email hoặc tên hiển thị. Tối thiểu 2 ký tự.")
            @RequestParam(required = false) String q,
            @Parameter(description = "Lọc vai trò: CANDIDATE, RECRUITER, ADMIN")
            @RequestParam(required = false) RoleName role,
            @Parameter(description = "Lọc trạng thái tài khoản: ACTIVE, DISABLED")
            @RequestParam(required = false) UserStatus status,
            @Parameter(description = "true = đang khóa, false = không khóa")
            @RequestParam(required = false) Boolean locked,
            @Parameter(description = "Trang, bắt đầu từ 0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số phần tử mỗi trang, 1-100")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sắp xếp, mặc định createdAt,desc")
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        PagedResult<User> result = adminUserUseCases.listUsers(
                new AdminUserSearchQuery(q, role, status, locked, page, size, sort));
        return ResponseEntity.ok(ApiResult.ok(AdminPageResponse.from(result, AdminUserSummaryResponse::from)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết tài khoản người dùng (kèm danh sách công ty sở hữu nếu là Recruiter)")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> getUserDetail(
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails admin,
            @Parameter(description = "ID người dùng") @PathVariable UUID id) {
        AdminUserDetailResult detail = adminUserUseCases.getUserDetailWithCompanies(admin.getId(), id);
        return ResponseEntity.ok(ApiResult.ok(AdminUserDetailResponse.from(detail.user(), detail.ownedCompanies())));
    }

    @PatchMapping("/{id}/lock")
    @Operation(summary = "Khóa tài khoản người dùng kèm lý do")
    public ResponseEntity<ApiResult<LockUserResponse>> lockUser(
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails admin,
            @Parameter(description = "ID người dùng cần khóa") @PathVariable UUID id,
            @Valid @RequestBody AdminReasonRequest request) {
        LockUserResult result = adminUserUseCases.lockUser(admin.getId(), id, request.reason());
        return ResponseEntity.ok(ApiResult.ok(LockUserResponse.from(result)));
    }

    @PatchMapping("/{id}/unlock")
    @Operation(summary = "Mở khóa tài khoản người dùng kèm lý do")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> unlockUser(
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails admin,
            @Parameter(description = "ID người dùng cần mở khóa") @PathVariable UUID id,
            @Valid @RequestBody AdminReasonRequest request) {
        User user = adminUserUseCases.unlockUser(admin.getId(), id, request.reason());
        return ResponseEntity.ok(ApiResult.ok(AdminUserDetailResponse.from(user)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa mềm tài khoản người dùng và thu hồi các phiên đăng nhập")
    public ResponseEntity<Void> deleteUser(
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails admin,
            @Parameter(description = "ID người dùng cần xóa") @PathVariable UUID id,
            @Valid @RequestBody AdminReasonRequest request) {
        adminUserUseCases.deleteUser(admin.getId(), id, request.reason());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/roles")
    @Operation(summary = "Cập nhật vai trò người dùng (bao gồm cấp/thu hồi quyền ADMIN)")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> updateUserRoles(
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails admin,
            @Parameter(description = "ID người dùng") @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRolesRequest request) {
        User user = adminUserUseCases.updateUserRoles(admin.getId(), id, request.roles(), request.reason());
        return ResponseEntity.ok(ApiResult.ok(AdminUserDetailResponse.from(user)));
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Lấy lịch sử xử lý tài khoản")
    public ResponseEntity<ApiResult<AdminPageResponse<UserActionLogResponse>>> getUserHistory(
            @Parameter(description = "ID người dùng") @PathVariable UUID id,
            @Parameter(description = "Lọc loại thao tác: LOCK, UNLOCK, ROLE_UPDATE")
            @RequestParam(required = false) UserActionType action,
            @Parameter(description = "Trang, bắt đầu từ 0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số phần tử mỗi trang")
            @RequestParam(defaultValue = "20") int size) {
        PagedResult<UserActionLog> result = adminUserUseCases.getUserHistory(id, action, page, size);
        return ResponseEntity.ok(ApiResult.ok(AdminPageResponse.from(result, UserActionLogResponse::from)));
    }
}
