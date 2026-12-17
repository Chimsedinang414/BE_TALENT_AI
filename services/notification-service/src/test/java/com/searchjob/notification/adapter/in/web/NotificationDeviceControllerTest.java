package com.searchjob.notification.adapter.in.web;

import com.searchjob.notification.entity.NotificationDevice;
import com.searchjob.notification.exception.GlobalExceptionHandler;
import com.searchjob.notification.security.NotificationPrincipal;
import com.searchjob.notification.service.NotificationDeviceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificationDeviceControllerTest {
    private static final String PATH = "/api/v1/notifications/devices";
    private final NotificationDeviceService devices = mock(NotificationDeviceService.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(new NotificationPrincipal("alice", null), null, "ROLE_CANDIDATE"));
        mvc = MockMvcBuilders.standaloneSetup(new NotificationDeviceController(devices))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void keepsOriginalResponseAndUsesAuthenticatedOwner() throws Exception {
        NotificationDevice saved = new NotificationDevice();
        saved.id = "device-id";
        saved.token = "private";
        saved.platform = "android";
        when(devices.register(eq("alice"), any())).thenReturn(saved);
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"private","platform":"ANDROID"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("device-id"))
                .andExpect(jsonPath("$.data.platform").value("android"))
                .andExpect(jsonPath("$.data.token").doesNotExist());
        mvc.perform(delete(PATH + "/device-id"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.removed").value(true));
        verify(devices).unregister("alice", "device-id");
    }

    @Test
    void rejectsMalformedInstallationBeforeWriting() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"private","platform":"android","installationId":"invalid"}
                                """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(devices);
    }
}
