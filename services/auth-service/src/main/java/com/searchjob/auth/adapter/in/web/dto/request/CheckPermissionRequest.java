package com.searchjob.auth.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public class CheckPermissionRequest {

    @NotNull(message = "User ID is required")
    @Schema(description = "UUID người dùng cần kiểm tra. Thay bằng ID thật từ register/login/me.", example = "123e4567-e89b-12d3-a456-426614174000")
    private UUID userId;

    @NotBlank(message = "Resource is required")
    @Schema(description = "Tên tài nguyên trong RBAC.", example = "job_post")
    private String resource;

    @NotBlank(message = "Action is required")
    @Schema(description = "Hành động cần kiểm tra trên tài nguyên.", example = "create")
    private String action;

    public CheckPermissionRequest() {}

    public CheckPermissionRequest(UUID userId, String resource, String action) {
        this.userId = userId;
        this.resource = resource;
        this.action = action;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private UUID userId;
        private String resource;
        private String action;

        public Builder userId(UUID userId) { this.userId = userId; return this; }
        public Builder resource(String resource) { this.resource = resource; return this; }
        public Builder action(String action) { this.action = action; return this; }
        public CheckPermissionRequest build() { return new CheckPermissionRequest(userId, resource, action); }
    }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getResource() { return resource; }
    public void setResource(String resource) { this.resource = resource; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
}
