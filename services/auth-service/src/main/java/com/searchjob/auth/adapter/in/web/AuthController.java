package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.adapter.in.web.dto.request.ChangePasswordRequest;
import com.searchjob.auth.adapter.in.web.dto.request.CheckPermissionRequest;
import com.searchjob.auth.adapter.in.web.dto.request.ForgotPasswordRequest;
import com.searchjob.auth.adapter.in.web.dto.request.LoginRequest;
import com.searchjob.auth.adapter.in.web.dto.request.RefreshTokenRequest;
import com.searchjob.auth.adapter.in.web.dto.request.RegisterRequest;
import com.searchjob.auth.adapter.in.web.dto.request.ResetPasswordRequest;
import com.searchjob.auth.adapter.in.web.dto.request.SocialLoginRequest;
import com.searchjob.auth.adapter.in.web.dto.request.UpdateMeRequest;
import com.searchjob.auth.adapter.in.web.dto.request.VerifyOtpRequest;
import com.searchjob.auth.adapter.in.web.dto.response.AuthResponse;
import com.searchjob.auth.adapter.in.web.dto.response.CheckPermissionResponse;
import com.searchjob.auth.adapter.in.web.dto.response.TokenResponse;
import com.searchjob.auth.adapter.in.web.dto.response.UserResponse;
import com.searchjob.auth.adapter.in.web.mapper.AuthWebMapper;
import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.application.port.in.PasswordUseCases;
import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.in.SocialAuthUseCase;
import com.searchjob.auth.security.userdetails.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Inbound REST adapter exposing authentication, token, password, profile, and RBAC endpoints. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthUseCases authUseCases;
    private final RbacUseCases rbacUseCases;
    private final PasswordUseCases passwordUseCases;
    private final SocialAuthUseCase socialAuthUseCase;
    private final AuthWebMapper webMapper;

    @Autowired
    public AuthController(
            AuthUseCases authUseCases,
            RbacUseCases rbacUseCases,
            PasswordUseCases passwordUseCases,
            SocialAuthUseCase socialAuthUseCase,
            AuthWebMapper webMapper) {
        this.authUseCases = authUseCases;
        this.rbacUseCases = rbacUseCases;
        this.passwordUseCases = passwordUseCases;
        this.socialAuthUseCase = socialAuthUseCase;
        this.webMapper = webMapper;
    }

    public AuthController(
            AuthUseCases authUseCases,
            RbacUseCases rbacUseCases,
            PasswordUseCases passwordUseCases,
            SocialAuthUseCase socialAuthUseCase) {
        this(authUseCases, rbacUseCases, passwordUseCases, socialAuthUseCase, new AuthWebMapper());
    }

    @Tag(name = "Authentication", description = "Đăng ký, đăng nhập và xác thực người dùng")
    @Operation(
        summary = "Đăng ký tài khoản mới",
        description = "Tạo tài khoản mới với role CANDIDATE hoặc RECRUITER. "
            + "Trả về thông tin user kèm JWT access token và refresh token. Không cần Authorize. "
            + "Mật khẩu 8–128 ký tự, gồm chữ hoa, chữ thường và chữ số. ADMIN được chuyển thành CANDIDATE."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Đăng ký thành công"),
        @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ (VALIDATION_ERROR)"),
        @ApiResponse(responseCode = "409", description = "Email đã tồn tại (EMAIL_ALREADY_EXISTS)")
    })
    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = webMapper.toAuthResponse(authUseCases.register(webMapper.toCommand(request)));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
            "success", true,
            "data", response
        ));
    }

    @Tag(name = "Authentication")
    @Operation(
        summary = "Đăng nhập",
        description = "Xác thực bằng email và password. "
            + "Trả về thông tin user kèm JWT access token và refresh token."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Đăng nhập thành công"),
        @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ (VALIDATION_ERROR)"),
        @ApiResponse(responseCode = "401", description = "Sai email hoặc mật khẩu (INVALID_CREDENTIALS)"),
        @ApiResponse(responseCode = "403", description = "Tài khoản bị khóa (ACCOUNT_LOCKED)")
    })
    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = webMapper.toAuthResponse(authUseCases.login(webMapper.toCommand(request)));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", response
        ));
    }

    @Tag(name = "Authentication")
    @Operation(
        summary = "Đăng nhập bằng mạng xã hội",
        description = "Xác thực qua Google hoặc Facebook OAuth2 token. "
            + "Google ID token phải có aud khớp GOOGLE_CLIENT_ID. Facebook user access token phải qua "
            + "debug_token và có app_id khớp FACEBOOK_CLIENT_ID. Token sai ứng dụng hoặc không hợp lệ trả 401; "
            + "chưa cấu hình nhà cung cấp trả 503. Nếu tài khoản chưa tồn tại, hệ thống tự tạo mới."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Đăng nhập mạng xã hội thành công"),
        @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ (VALIDATION_ERROR)"),
        @ApiResponse(responseCode = "401", description = "Token OAuth2 không hợp lệ (SOCIAL_AUTH_FAILED)")
    })
    @PostMapping("/social-login")
    public ResponseEntity<Map<String, Object>> socialLogin(@Valid @RequestBody SocialLoginRequest request) {
        AuthResponse response = webMapper.toAuthResponse(
                socialAuthUseCase.loginWithSocial(webMapper.toCommand(request)));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", response
        ));
    }

    @Tag(name = "Token Management", description = "Quản lý JWT token: làm mới và thu hồi")
    @Operation(
        summary = "Làm mới access token",
        description = "Dùng refresh token hợp lệ để nhận cặp access/refresh token mới. "
            + "Refresh token cũ sẽ bị revoke ngay sau khi sử dụng (rotation)."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Token làm mới thành công"),
        @ApiResponse(responseCode = "401", description = "Refresh token không hợp lệ hoặc hết hạn")
    })
    @PostMapping("/refresh")
    public ResponseEntity<Map<String, Object>> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        TokenResponse tokens = webMapper.toTokenResponse(authUseCases.refreshToken(request.getRefreshToken()));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("tokens", tokens)
        ));
    }

    @Tag(name = "Token Management")
    @Operation(
        summary = "Đăng xuất",
        description = "Thu hồi refresh token hiện tại. Access token vẫn có hiệu lực cho đến khi hết hạn."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Đăng xuất thành công")
    })
    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(
        @Valid @RequestBody RefreshTokenRequest request,
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        String accessToken = null;
        if (authorization != null && authorization.startsWith("Bearer ")) {
            accessToken = authorization.substring(7).trim();
        }
        authUseCases.logout(request.getRefreshToken(), accessToken);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Logged out successfully"
        ));
    }

    @Tag(name = "Password Management", description = "Đổi mật khẩu, quên mật khẩu và đặt lại mật khẩu")
    @Operation(
        summary = "Đổi mật khẩu (cần đăng nhập)",
        description = "Đổi mật khẩu cho user đang đăng nhập. Yêu cầu nhập mật khẩu hiện tại để xác minh. "
            + "Sau khi đổi, tất cả refresh token hiện có sẽ bị revoke."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Đổi mật khẩu thành công"),
        @ApiResponse(responseCode = "400", description = "Mật khẩu mới không hợp lệ"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @PostMapping("/change-password")
    public ResponseEntity<Map<String, Object>> changePassword(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails userDetails,
        @Valid @RequestBody ChangePasswordRequest request
    ) {
        passwordUseCases.changePassword(userDetails.getId(), webMapper.toCommand(request));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Password changed successfully. Please log in with your new password."
        ));
    }

    @Tag(name = "Password Management")
    @Operation(
        summary = "Yêu cầu đặt lại mật khẩu (Forgot password)",
        description = "Nếu email thuộc tài khoản có thể đăng nhập, gửi hướng dẫn đặt lại mật khẩu tới email đó. "
            + "Response luôn giống nhau để không tiết lộ email có đăng ký hay không. Liên kết reset có hiệu lực 15 phút và chỉ dùng một lần."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Yêu cầu được ghi nhận nếu email thuộc một tài khoản")
    })
    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, Object>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordUseCases.requestPasswordReset(request.getEmail());
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "If an account exists with that email, password reset instructions have been sent."
        ));
    }

    @Tag(name = "Password Management")
    @Operation(
        summary = "Xác thực OTP đặt lại mật khẩu",
        description = "Kiểm tra OTP trước khi hiển thị form nhập mật khẩu mới. OTP vẫn được kiểm tra lại khi reset."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "OTP hợp lệ"),
        @ApiResponse(responseCode = "400", description = "OTP không hợp lệ, đã hết hạn hoặc đã sử dụng")
    })
    @PostMapping("/verify-otp")
    public ResponseEntity<Map<String, Object>> verifyOtp(@Valid @RequestBody VerifyOtpRequest request) {
        passwordUseCases.verifyOtp(request.getToken());
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "OTP verified successfully."
        ));
    }

    @Tag(name = "Password Management")
    @Operation(
        summary = "Đặt lại mật khẩu bằng reset token",
        description = "Dùng reset token nhận được qua email để đặt mật khẩu mới. "
            + "Token chỉ sử dụng được một lần và có hiệu lực 15 phút."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Đặt lại mật khẩu thành công"),
        @ApiResponse(responseCode = "400", description = "Token không hợp lệ, đã hết hạn hoặc đã sử dụng")
    })
    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, Object>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordUseCases.resetPassword(webMapper.toCommand(request));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Password has been reset successfully. Please log in with your new password."
        ));
    }

    @Tag(name = "User Profile", description = "Xem thông tin người dùng hiện tại")
    @Operation(
        summary = "Lấy thông tin người dùng hiện tại",
        description = "Trả về hồ sơ cá nhân, roles và permissions của user đang đăng nhập."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Lấy thông tin thành công"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getProfile(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails userDetails
    ) {
        UserResponse profile = webMapper.toUserResponse(authUseCases.getProfile(userDetails.getId()));
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("profile", profile)
        ));
    }

    @Tag(name = "User Profile")
    @Operation(
        summary = "Cập nhật thông tin tài khoản hiện tại",
        description = "Cập nhật họ tên, số điện thoại và địa chỉ của ứng viên, nhà tuyển dụng hoặc quản trị viên."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Cập nhật thông tin thành công"),
        @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn")
    })
    @PatchMapping("/me")
    public ResponseEntity<Map<String, Object>> updateProfile(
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

    @Tag(name = "RBAC", description = "Kiểm tra phân quyền Role-Based Access Control")
    @Operation(
        summary = "Kiểm tra quyền của user",
        description = "Kiểm tra xem user có permission cụ thể hay không. "
            + "API hiện yêu cầu đăng nhập; chưa giới hạn riêng tài khoản service. "
            + "Khi thiếu quyền vẫn trả HTTP 200 với allowed=false, không phải HTTP 403."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Kết quả kiểm tra quyền"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập")
    })
    @PostMapping("/check-permission")
    public ResponseEntity<Map<String, Object>> checkPermission(@Valid @RequestBody CheckPermissionRequest request) {
        boolean allowed = rbacUseCases.checkPermission(
                request.getUserId(), request.getResource(), request.getAction());
        CheckPermissionResponse response = new CheckPermissionResponse(
                allowed,
                allowed ? null : "User lacks permission '" + request.getResource() + ":" + request.getAction() + "'"
        );

        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", response
        ));
    }

    @Tag(name = "RBAC")
    @Operation(
        summary = "Candidate Dashboard (test phân quyền)",
        description = "Endpoint test: chỉ user có role CANDIDATE hoặc ADMIN mới truy cập được."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Có quyền truy cập"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
        @ApiResponse(responseCode = "403", description = "Không có quyền (role không phù hợp)")
    })
    @GetMapping("/candidate-dashboard")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getCandidateDashboard(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Candidate Dashboard",
            "userId", user.getId(),
            "roles", user.getAuthorities()
        ));
    }

    @Tag(name = "RBAC")
    @Operation(
        summary = "Recruiter Dashboard (test phân quyền)",
        description = "Endpoint test: chỉ user có role RECRUITER hoặc ADMIN mới truy cập được."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Có quyền truy cập"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
        @ApiResponse(responseCode = "403", description = "Không có quyền (role không phù hợp)")
    })
    @GetMapping("/recruiter-dashboard")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getRecruiterDashboard(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Recruiter Dashboard",
            "userId", user.getId(),
            "roles", user.getAuthorities()
        ));
    }

    @Tag(name = "RBAC")
    @Operation(
        summary = "Admin Dashboard (test phân quyền)",
        description = "Endpoint test: chỉ user có role ADMIN mới truy cập được."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Có quyền truy cập"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
        @ApiResponse(responseCode = "403", description = "Không có quyền (role không phù hợp)")
    })
    @GetMapping("/admin-dashboard")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> getAdminDashboard(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Admin Dashboard",
            "userId", user.getId()
        ));
    }

    @Tag(name = "RBAC")
    @Operation(
        summary = "Create Job Test (test permission-based access)",
        description = "Endpoint test: cần permission 'job_post:create' hoặc role ADMIN."
    )
    @SecurityRequirement(name = "Bearer Authentication")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Có quyền tạo job posting"),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
        @ApiResponse(responseCode = "403", description = "Không có quyền job_post:create")
    })
    @PostMapping("/create-job-test")
    @PreAuthorize("hasAuthority('job_post:create') or hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> createJobTest(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Authorized: You have permission to create a job posting!",
            "userId", user.getId()
        ));
    }
}
