package com.searchjob.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public class CheckPermissionRequest {

    @NotNull(message = "User ID is required")
    private UUID userId;

    @NotBlank(message = "Resource is required")
    private String resource;

    @NotBlank(message = "Action is required")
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
