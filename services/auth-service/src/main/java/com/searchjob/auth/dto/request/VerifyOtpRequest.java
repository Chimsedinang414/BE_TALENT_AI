package com.searchjob.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public class VerifyOtpRequest {

    @NotBlank(message = "OTP is required")
    @Schema(description = "Mã OTP nhận được qua email.", example = "123456")
    private String token;

    public VerifyOtpRequest() {}

    public VerifyOtpRequest(String token) {
        this.token = token;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}
