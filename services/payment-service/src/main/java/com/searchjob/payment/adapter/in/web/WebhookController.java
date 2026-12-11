package com.searchjob.payment.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.config.WebhookSecurityProperties;
import com.searchjob.payment.domain.exception.AmountMismatchException;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.OrderNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Inbound REST web adapter ingesting payment gateway asynchronous webhook and VNPay IPN/Return callbacks. */
@RestController
@RequestMapping("/api/v1/webhooks")
@Tag(name = "Payment Webhooks", description = "Endpoints tiếp nhận callback bất đồng bộ từ các cổng thanh toán (VNPay, MoMo, ZaloPay)")
public class WebhookController {

    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);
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

    @GetMapping("/vnpay")
    @Operation(summary = "Tiếp nhận VNPay IPN callback (GET query string)",
            description = "Endpoint chuẩn VNPay v2.1.0 IPN xác thực chữ ký HMAC-SHA512 qua query params và trả JSON theo định dạng RspCode/Message.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Phản hồi theo chuẩn VNPay IPN (RspCode: 00, 01, 04, 97, 99)")
    })
    public ResponseEntity<Map<String, String>> handleVnpayIpn(HttpServletRequest request) {
        String rawQuery = request.getQueryString() != null ? request.getQueryString() : "";
        String clientIp = resolveClientIp(request);
        String headersJson = extractHeadersAsJson(request);

        try {
            paymentWebhookService.processVnpayWebhook(rawQuery, headersJson, clientIp);
            return ResponseEntity.ok(vnpayIpnResponse("00", "Confirm Success"));
        } catch (InvalidSignatureException e) {
            log.warn("VNPay IPN invalid checksum: {}", e.getMessage());
            return ResponseEntity.ok(vnpayIpnResponse("97", "Invalid Checksum"));
        } catch (OrderNotFoundException e) {
            log.warn("VNPay IPN order not found: {}", e.getMessage());
            return ResponseEntity.ok(vnpayIpnResponse("01", "Order not found"));
        } catch (AmountMismatchException e) {
            log.warn("VNPay IPN amount mismatch: {}", e.getMessage());
            return ResponseEntity.ok(vnpayIpnResponse("04", "Invalid amount"));
        } catch (Exception e) {
            log.error("VNPay IPN processing error: {}", e.getMessage(), e);
            return ResponseEntity.ok(vnpayIpnResponse("99", "Unknown error"));
        }
    }

    @GetMapping("/vnpay/return")
    @Operation(summary = "Tiếp nhận VNPay Return URL sau khi người dùng thanh toán",
            description = "Xác thực chữ ký HMAC-SHA512 và đồng bộ trạng thái đơn hàng idempotent (hữu ích khi test sandbox local không có public IPN).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Return URL hợp lệ và đã xác nhận trạng thái đơn hàng"),
            @ApiResponse(responseCode = "400", description = "Chữ ký VNPay không hợp lệ (INVALID_WEBHOOK_SIGNATURE)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<Map<String, Object>> handleVnpayReturn(HttpServletRequest request) {
        String rawQuery = request.getQueryString() != null ? request.getQueryString() : "";
        String clientIp = resolveClientIp(request);
        String headersJson = extractHeadersAsJson(request);

        paymentWebhookService.processVnpayWebhook(rawQuery, headersJson, clientIp);

        String responseCode = request.getParameter("vnp_ResponseCode");
        String txnRef = request.getParameter("vnp_TxnRef");
        boolean success = "00".equals(responseCode);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", success ? "PAID" : "FAILED");
        response.put("orderCode", txnRef);
        response.put("responseCode", responseCode != null ? responseCode : "");
        response.put("message", success ? "Payment confirmed via VNPay return" : "VNPay payment did not succeed");
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{provider}")
    @Operation(summary = "Tiếp nhận webhook từ cổng thanh toán",
            description = "Các endpoint hỗ trợ: /vnpay, /momo, /zalopay (và alias cũ /vietqr, /payos ánh xạ sang VNPay). Chữ ký được kiểm tra theo từng nhà cung cấp.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook được xử lý thành công"),
            @ApiResponse(responseCode = "400", description = "Chữ ký webhook không hợp lệ (INVALID_WEBHOOK_SIGNATURE)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<Map<String, Object>> handleWebhook(
            @Parameter(description = "Nhà cung cấp cổng thanh toán (vnpay, momo, zalopay; alias cũ: vietqr, payos)", example = "vnpay")
            @PathVariable String provider,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Payload JSON hoặc query string gốc từ cổng thanh toán để xác thực chữ ký")
            @RequestBody String rawPayload,
            HttpServletRequest request) {
        String clientIp = resolveClientIp(request);
        String headersJson = extractHeadersAsJson(request);

        paymentWebhookService.processWebhook(provider, rawPayload, headersJson, clientIp);

        Map<String, Object> response = new HashMap<>();
        if ("zalopay".equalsIgnoreCase(provider)) {
            response.put("return_code", 1);
            response.put("return_message", "success");
        } else if ("vnpay".equalsIgnoreCase(provider)) {
            response.put("RspCode", "00");
            response.put("Message", "Confirm Success");
        } else {
            response.put("status", "success");
            response.put("message", "Webhook processed successfully");
        }
        return ResponseEntity.ok(response);
    }

    private static Map<String, String> vnpayIpnResponse(String rspCode, String message) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("RspCode", rspCode);
        body.put("Message", message);
        return body;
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
