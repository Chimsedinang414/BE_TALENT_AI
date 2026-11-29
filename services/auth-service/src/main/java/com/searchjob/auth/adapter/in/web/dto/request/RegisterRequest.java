package com.searchjob.auth.adapter.in.web.dto.request;

import com.searchjob.auth.domain.model.RoleName;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class RegisterRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email address format")
    @Size(max = 255, message = "Email cannot exceed 255 characters")
    @Schema(description = "Email duy nhất của tài khoản.", example = "candidate@example.com")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$",
        message = "Password must contain at least one uppercase letter, one lowercase letter, and one number"
    )
    @Schema(description = "Mật khẩu 8–128 ký tự, gồm chữ hoa, chữ thường và chữ số.", example = "Password@123")
    private String password;

    @NotBlank(message = "Display name is required")
    @Size(min = 2, max = 100, message = "Display name must be between 2 and 100 characters")
    @Schema(description = "Tên hiển thị, từ 2 đến 100 ký tự.", example = "Nguyen Van A")
    private String displayName;

    @Schema(description = "Vai trò đăng ký: CANDIDATE hoặc RECRUITER. Mặc định CANDIDATE; ADMIN bị chuyển thành CANDIDATE.", example = "CANDIDATE")
    private RoleName role = RoleName.CANDIDATE;

    public RegisterRequest() {}

    public RegisterRequest(String email, String password, String displayName, RoleName role) {
        this.email = email;
        this.password = password;
        this.displayName = displayName;
        this.role = role != null ? role : RoleName.CANDIDATE;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String email;
        private String password;
        private String displayName;
        private RoleName role = RoleName.CANDIDATE;

        public Builder email(String email) { this.email = email; return this; }
        public Builder password(String password) { this.password = password; return this; }
        public Builder displayName(String displayName) { this.displayName = displayName; return this; }
        public Builder role(RoleName role) { this.role = role; return this; }
        public RegisterRequest build() { return new RegisterRequest(email, password, displayName, role); }
    }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public RoleName getRole() { return role; }
    public void setRole(RoleName role) { this.role = role; }
}
