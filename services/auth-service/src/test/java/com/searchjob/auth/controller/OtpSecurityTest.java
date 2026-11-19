package com.searchjob.auth.controller;

import com.searchjob.auth.dto.request.VerifyOtpRequest;
import com.searchjob.auth.exception.PasswordResetTokenInvalidException;
import com.searchjob.auth.security.SecurityConfig;
import com.searchjob.auth.security.jwt.JwtAuthenticationEntryPoint;
import com.searchjob.auth.security.jwt.JwtAuthenticationFilter;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import com.searchjob.auth.security.userdetails.UserDetailsServiceImpl;
import com.searchjob.auth.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class})
class OtpSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean AuthService authService;
    @MockitoBean RbacService rbacService;
    @MockitoBean PasswordService passwordService;
    @MockitoBean SocialAuthService socialAuthService;
    @MockitoBean JwtTokenProvider tokenProvider;
    @MockitoBean UserDetailsServiceImpl userDetailsService;

    @Test void anonymousUserCanVerifyOtp() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-otp").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"123456\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        verify(passwordService).verifyOtp(argThat(request -> "123456".equals(request.getToken())));
    }

    @Test void invalidOtpStillFailsValidation() throws Exception {
        doThrow(new PasswordResetTokenInvalidException("Invalid OTP"))
                .when(passwordService).verifyOtp(any(VerifyOtpRequest.class));
        mvc.perform(post("/api/v1/auth/verify-otp").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"654321\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test void blankOtpIsRejectedBeforeCallingService() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-otp").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(passwordService);
    }

    @Test void profileStillRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(authService);
    }
}
