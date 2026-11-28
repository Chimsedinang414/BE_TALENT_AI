package com.searchjob.payment.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WebhookControllerTest {

    private MockMvc mockMvc;
    private StubWebhookService webhookService;

    @BeforeEach
    void setUp() {
        webhookService = new StubWebhookService();
        WebhookController controller = new WebhookController(webhookService, new ObjectMapper().findAndRegisterModules());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/vietqr returns 200 OK when processed successfully")
    void should_return_200_when_webhook_processed() throws Exception {
        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-123",
                    "code": "00",
                    "signature": "valid-sig"
                }
                """;

        mockMvc.perform(post("/api/v1/webhooks/vietqr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.message").value("Webhook processed successfully"));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/vietqr returns 400 when signature is invalid")
    void should_return_400_when_signature_invalid() throws Exception {
        webhookService.shouldFailSignature = true;

        String payload = """
                {
                    "orderCode": 123456,
                    "amount": 100000,
                    "reference": "REF-123",
                    "code": "00",
                    "signature": "invalid-sig"
                }
                """;

        mockMvc.perform(post("/api/v1/webhooks/vietqr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_WEBHOOK_SIGNATURE"));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/momo returns 200 OK when processed successfully")
    void should_return_200_when_momo_webhook_processed() throws Exception {
        String payload = """
                {
                    "orderId": "123456",
                    "amount": 100000,
                    "transId": 987654321,
                    "resultCode": 0,
                    "message": "Successful."
                }
                """;

        mockMvc.perform(post("/api/v1/webhooks/momo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.message").value("Webhook processed successfully"));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/zalopay returns the provider acknowledgement")
    void should_acknowledge_zalopay_callback() throws Exception {
        mockMvc.perform(post("/api/v1/webhooks/zalopay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":\"{}\",\"mac\":\"valid\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.return_code").value(1))
                .andExpect(jsonPath("$.return_message").value("success"));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/casso returns the strict-mode acknowledgement")
    void should_acknowledge_casso_callback() throws Exception {
        mockMvc.perform(post("/api/v1/webhooks/casso")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"error\":0,\"data\":{}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Webhook processed successfully"));
    }

    private static class StubWebhookService implements PaymentWebhookUseCase {
        boolean shouldFailSignature = false;

        @Override
        public void processVietQrWebhook(String rawPayload, String headersJson, String ipAddress) {
            processWebhook("VIETQR", rawPayload, headersJson, ipAddress);
        }

        @Override
        public void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress) {
            if (shouldFailSignature) {
                throw new InvalidSignatureException("Invalid signature");
            }
        }

        @Override
        public void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
        }
    }
}
