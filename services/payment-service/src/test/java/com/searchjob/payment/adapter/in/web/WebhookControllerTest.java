package com.searchjob.payment.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.domain.exception.AmountMismatchException;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.OrderNotFoundException;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
    @DisplayName("GET /api/v1/webhooks/vnpay returns RspCode 00 when IPN processed successfully")
    void should_return_vnpay_ipn_success_when_processed() throws Exception {
        mockMvc.perform(get("/api/v1/webhooks/vnpay")
                        .queryParam("vnp_TxnRef", "123456")
                        .queryParam("vnp_Amount", "49900000")
                        .queryParam("vnp_ResponseCode", "00")
                        .queryParam("vnp_SecureHash", "valid-sig"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("00"))
                .andExpect(jsonPath("$.Message").value("Confirm Success"));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/vnpay returns RspCode 97 when signature is invalid")
    void should_return_vnpay_ipn_97_when_signature_invalid() throws Exception {
        webhookService.nextException = new InvalidSignatureException("Invalid checksum");

        mockMvc.perform(get("/api/v1/webhooks/vnpay")
                        .queryParam("vnp_TxnRef", "123456")
                        .queryParam("vnp_SecureHash", "bad-sig"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("97"))
                .andExpect(jsonPath("$.Message").value("Invalid Checksum"));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/vnpay returns RspCode 01 when order not found and 04 when amount mismatches")
    void should_return_vnpay_ipn_error_codes_for_missing_order_and_amount_mismatch() throws Exception {
        webhookService.nextException = new OrderNotFoundException("Not found");
        mockMvc.perform(get("/api/v1/webhooks/vnpay").queryParam("vnp_TxnRef", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("01"));

        webhookService.nextException = new AmountMismatchException("Amount mismatch");
        mockMvc.perform(get("/api/v1/webhooks/vnpay").queryParam("vnp_TxnRef", "123456"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("04"));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/vnpay/return returns PAID status when return callback is valid")
    void should_return_paid_status_on_vnpay_return() throws Exception {
        mockMvc.perform(get("/api/v1/webhooks/vnpay/return")
                        .queryParam("vnp_TxnRef", "123456")
                        .queryParam("vnp_ResponseCode", "00")
                        .queryParam("vnp_SecureHash", "valid-sig"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.orderCode").value("123456"));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/vnpay returns RspCode 00 when processed successfully")
    void should_return_200_when_vnpay_post_webhook_processed() throws Exception {
        mockMvc.perform(post("/api/v1/webhooks/vnpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vnp_TxnRef\":\"123456\",\"vnp_Amount\":\"49900000\",\"vnp_ResponseCode\":\"00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("00"))
                .andExpect(jsonPath("$.Message").value("Confirm Success"));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/vnpay returns 400 when signature is invalid")
    void should_return_400_when_post_signature_invalid() throws Exception {
        webhookService.nextException = new InvalidSignatureException("Invalid signature");

        mockMvc.perform(post("/api/v1/webhooks/vnpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vnp_TxnRef\":\"123456\"}"))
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

    private static class StubWebhookService implements PaymentWebhookUseCase {
        RuntimeException nextException = null;

        @Override
        public void processVnpayWebhook(String rawPayload, String headersJson, String ipAddress) {
            processWebhook("VNPAY", rawPayload, headersJson, ipAddress);
        }

        @Override
        public void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress) {
            if (nextException != null) {
                throw nextException;
            }
        }

        @Override
        public void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
        }
    }
}
