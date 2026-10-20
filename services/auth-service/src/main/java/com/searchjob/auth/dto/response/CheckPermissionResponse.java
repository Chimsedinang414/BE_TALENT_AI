package com.searchjob.auth.dto.response;

public class CheckPermissionResponse {
    private boolean allowed;
    private String reason;

    public CheckPermissionResponse() {}

    public CheckPermissionResponse(boolean allowed, String reason) {
        this.allowed = allowed;
        this.reason = reason;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private boolean allowed;
        private String reason;

        public Builder allowed(boolean allowed) { this.allowed = allowed; return this; }
        public Builder reason(String reason) { this.reason = reason; return this; }
        public CheckPermissionResponse build() { return new CheckPermissionResponse(allowed, reason); }
    }

    public boolean isAllowed() { return allowed; }
    public void setAllowed(boolean allowed) { this.allowed = allowed; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
