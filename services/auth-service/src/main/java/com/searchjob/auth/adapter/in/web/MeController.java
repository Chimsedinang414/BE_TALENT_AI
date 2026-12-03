package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.adapter.in.web.dto.request.UpdateAvatarRequest;
import com.searchjob.auth.adapter.in.web.dto.request.UpdateMeRequest;
import com.searchjob.auth.adapter.in.web.dto.response.UserResponse;
import com.searchjob.auth.adapter.in.web.mapper.AuthWebMapper;
import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.security.userdetails.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Exposes /api/v1/me endpoints matching API Gateway routing and OpenAPI contract [Fix H-05].
 */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "User Profile", description = "Xem và cập nhật thông tin người dùng hiện tại")
@SecurityRequirement(name = "Bearer Authentication")
public class MeController {

    private final AuthUseCases authUseCases;
    private final AuthWebMapper webMapper;

    public MeController(AuthUseCases authUseCases, AuthWebMapper webMapper) {
        this.authUseCases = authUseCases;
        this.webMapper = webMapper;
    }

    @Operation(summary = "Lấy thông tin người dùng hiện tại (/api/v1/me)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Lấy thông tin thành công"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @GetMapping
    public ResponseEntity<Map<String, Object>> getMe(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails userDetails
    ) {
        UserResponse profile = webMapper.toUserResponse(authUseCases.getProfile(userDetails.getId()));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("profile", profile)
        ));
    }

    @Operation(summary = "Cập nhật thông tin tài khoản hiện tại (/api/v1/me)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Cập nhật thông tin thành công"),
        @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @PatchMapping
    public ResponseEntity<Map<String, Object>> updateMe(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails userDetails,
        @Valid @RequestBody UpdateMeRequest request
    ) {
        UserResponse profile = webMapper.toUserResponse(
                authUseCases.updateProfile(userDetails.getId(), webMapper.toCommand(request)));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("profile", profile)
        ));
    }

    @Operation(summary = "Cập nhật hoặc đồng bộ ảnh đại diện tài khoản hiện tại (/api/v1/me/avatar)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Cập nhật ảnh đại diện thành công"),
        @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @PutMapping("/avatar")
    public ResponseEntity<Map<String, Object>> updateAvatar(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails userDetails,
        @Valid @RequestBody UpdateAvatarRequest request
    ) {
        UserResponse profile = webMapper.toUserResponse(
                authUseCases.updateAvatar(userDetails.getId(), request.avatarUrl()));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("profile", profile)
        ));
    }

    @Operation(summary = "Xóa ảnh đại diện tài khoản hiện tại (/api/v1/me/avatar)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Xóa ảnh đại diện thành công"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @DeleteMapping("/avatar")
    public ResponseEntity<Map<String, Object>> deleteAvatar(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails userDetails
    ) {
        UserResponse profile = webMapper.toUserResponse(
                authUseCases.updateAvatar(userDetails.getId(), null));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("profile", profile)
        ));
    }
}
