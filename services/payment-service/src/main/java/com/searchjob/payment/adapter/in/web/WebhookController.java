package com.searchjob.payment.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.config.WebhookSecurityProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Inbound REST web adapter ingesting payment gateway asynchronous webhook callbacks. */
@RestController
@RequestMapping("/api/v1/webhooks")
@Tag(name = "Payment Webhooks", description = "Endpoints tiếp nhận callback bất đồng bộ từ các cổng thanh toán")
public class WebhookController {

    private static final Set<String> SENSITIVE_HEADERS = Set.of(
            "authorization", "cookie", "set-cookie", "x-api-key", "proxy-authorization", "x-client-id", "secure-token"
    );

    private final PaymentWebhookUseCase paymentWebhookService;
    private final ObjectMapper objectMapper;
    private final boolean trustProxyHeaders;

    public WebhookController(PaymentWebhookUseCase paymentWebhookService, ObjectMapper objectMapper) {
        this(paymentWebhookService, objectMapper, null);
    }

    @Autowired
    public WebhookController(
            PaymentWebhookUseCase paymentWebhookService,
            ObjectMapper objectMapper,
            @Autowired(required = false) WebhookSecurityProperties securityProperties) {
        this.paymentWebhookService = paymentWebhookService;
        this.objectMapper = objectMapper;
        this.trustProxyHeaders = securityProperties == null || securityProperties.isTrustProxyHeaders();
    }

    @PostMapping("/{provider}")
    @Operation(summary = "Tiếp nhận webhook từ cổng thanh toán",
            description = "Các endpoint hỗ trợ: /vietqr, /casso, /momo, /zalopay và /payos. Chữ ký được kiểm tra theo từng nhà cung cấp.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook được xử lý thành công"),
            @ApiResponse(responseCode = "400", description = "Chữ ký webhook không hợp lệ (INVALID_WEBHOOK_SIGNATURE)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<Map<String, Object>> handleWebhook(
            @Parameter(description = "Nhà cung cấp cổng thanh toán hoặc webhook (vietqr, casso, momo, zalopay, payos)", example = "casso")
            @PathVariable String provider,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Payload JSON gốc từ cổng thanh toán để xác thực chữ ký")
            @RequestBody String rawPayload,
            HttpServletRequest request) {
        String clientIp = resolveClientIp(request);
        String headersJson = extractHeadersAsJson(request);

        paymentWebhookService.processWebhook(provider, rawPayload, headersJson, clientIp);

        Map<String, Object> response = new HashMap<>();
        if ("zalopay".equalsIgnoreCase(provider)) {
            response.put("return_code", 1);
            response.put("return_message", "success");
        } else if ("casso".equalsIgnoreCase(provider)) {
            response.put("success", true);
            response.put("message", "Webhook processed successfully");
        } else {
            response.put("status", "success");
            response.put("message", "Webhook processed successfully");
        }
        return ResponseEntity.ok(response);
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (trustProxyHeaders) {
            String xForwardedFor = request.getHeader("X-Forwarded-For");
            if (xForwardedFor != null && !xForwardedFor.isBlank()) {
                return xForwardedFor.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private String extractHeadersAsJson(HttpServletRequest request) {
        try {
            Map<String, String> map = new HashMap<>();
            Enumeration<String> headerNames = request.getHeaderNames();
            if (headerNames != null) {
                while (headerNames.hasMoreElements()) {
                    String name = headerNames.nextElement();
                    String value = request.getHeader(name);
                    if (SENSITIVE_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                        map.put(name, "[REDACTED]");
                    } else {
                        map.put(name, value);
                    }
                }
            }
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }
}
