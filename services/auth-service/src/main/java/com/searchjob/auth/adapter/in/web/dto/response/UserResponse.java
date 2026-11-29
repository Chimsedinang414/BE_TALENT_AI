package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.domain.model.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public class UserResponse {
    @Schema(description = "UUID tài khoản.", example = "123e4567-e89b-12d3-a456-426614174000")
    private UUID id;
    @Schema(description = "Email tài khoản.", example = "candidate@example.com")
    private String email;
    @Schema(description = "Tên hiển thị.", example = "Nguyen Van A")
    private String displayName;
    @Schema(description = "URL ảnh đại diện, có thể null.", example = "https://example.com/avatar.png")
    private String avatarUrl;
    @Schema(description = "Số điện thoại liên hệ.")
    private String phone;
    @Schema(description = "Địa chỉ liên hệ.")
    private String address;
    @Schema(description = "Trạng thái tài khoản.", example = "ACTIVE")
    private UserStatus status;
    @Schema(description = "Email đã được xác minh hay chưa.", example = "false")
    private boolean emailVerified;
    @Schema(description = "Các vai trò được gán cho tài khoản.", example = "[\"CANDIDATE\"]")
    private Set<String> roles;
    @Schema(description = "Các quyền từ vai trò, dạng resource:action.", example = "[\"profile:read\"]")
    private Set<String> permissions;
    @Schema(description = "Thời điểm tạo tài khoản theo ISO 8601 UTC.", example = "2026-11-02T03:00:00Z")
    private Instant createdAt;

    public UserResponse() {}

    public UserResponse(UUID id, String email, String displayName, String avatarUrl, UserStatus status,
                        boolean emailVerified, Set<String> roles, Set<String> permissions, Instant createdAt) {
        this(id, email, displayName, avatarUrl, null, null, status, emailVerified, roles, permissions, createdAt);
    }

    public UserResponse(UUID id, String email, String displayName, String avatarUrl, String phone, String address,
                        UserStatus status, boolean emailVerified, Set<String> roles, Set<String> permissions,
                        Instant createdAt) {
        this.id = id;
        this.email = email;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.phone = phone;
        this.address = address;
        this.status = status;
        this.emailVerified = emailVerified;
        this.roles = roles;
        this.permissions = permissions;
        this.createdAt = createdAt;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private UUID id;
        private String email;
        private String displayName;
        private String avatarUrl;
        private String phone;
        private String address;
        private UserStatus status;
        private boolean emailVerified;
        private Set<String> roles;
        private Set<String> permissions;
        private Instant createdAt;

        public Builder id(UUID id) { this.id = id; return this; }
        public Builder email(String email) { this.email = email; return this; }
        public Builder displayName(String displayName) { this.displayName = displayName; return this; }
        public Builder avatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; return this; }
        public Builder phone(String phone) { this.phone = phone; return this; }
        public Builder address(String address) { this.address = address; return this; }
        public Builder status(UserStatus status) { this.status = status; return this; }
        public Builder emailVerified(boolean emailVerified) { this.emailVerified = emailVerified; return this; }
        public Builder roles(Set<String> roles) { this.roles = roles; return this; }
        public Builder permissions(Set<String> permissions) { this.permissions = permissions; return this; }
        public Builder createdAt(Instant createdAt) { this.createdAt = createdAt; return this; }
        public UserResponse build() {
            return new UserResponse(id, email, displayName, avatarUrl, phone, address, status, emailVerified, roles, permissions, createdAt);
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public UserStatus getStatus() { return status; }
    public void setStatus(UserStatus status) { this.status = status; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }
    public Set<String> getRoles() { return roles; }
    public void setRoles(Set<String> roles) { this.roles = roles; }
    public Set<String> getPermissions() { return permissions; }
    public void setPermissions(Set<String> permissions) { this.permissions = permissions; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
