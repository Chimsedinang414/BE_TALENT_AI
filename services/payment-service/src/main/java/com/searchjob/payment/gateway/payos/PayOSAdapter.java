package com.searchjob.payment.gateway.payos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.config.PayOSProperties;
import com.searchjob.payment.dto.request.PayOSWebhookPayload;
import com.searchjob.payment.exception.PaymentGatewayException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentLinkCommand;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Component
public class PayOSAdapter implements PaymentGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(PayOSAdapter.class);
    private static final String PROVIDER_NAME = "PAYOS";

    private final PayOSProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public PayOSAdapter(PayOSProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(properties.getBaseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
        if (isMockMode()) {
            log.info("PayOS credentials not configured or in mock mode. Returning simulated payment link for orderCode: {}",
                    command.orderCode());
            return new PaymentLinkResult(
                    command.orderCode(),
                    "https://pay.payos.vn/web/mock-" + command.orderCode(),
                    "00020101021238540010A0000007270124000697041501101133666688520400005303704540"
                            + command.amount().longValue() + "5802VN62180814MOCK" + command.orderCode() + "6304",
                    "mock-link-id-" + command.orderCode(),
                    "PENDING"
            );
        }

        try {
            long amount = command.amount().longValueExact();
            String description = sanitizeDescription(command.description(), command.orderCode());

            String dataToSign = PayOSSignatureUtils.createPaymentRequestDataString(
                    amount, command.cancelUrl(), description, command.orderCode(), command.returnUrl()
            );
            String signature = PayOSSignatureUtils.calculateHmacSha256(dataToSign, properties.getChecksumKey());

            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("orderCode", command.orderCode());
            requestBody.put("amount", amount);
            requestBody.put("description", description);
            requestBody.put("returnUrl", command.returnUrl());
            requestBody.put("cancelUrl", command.cancelUrl());
            requestBody.put("signature", signature);

            log.debug("Sending payment creation request to PayOS: orderCode={}", command.orderCode());

            String responseBody = restClient.post()
                    .uri("/v2/payment-requests")
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey())
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            String code = root.path("code").asText();
            if (!"00".equals(code)) {
                String desc = root.path("desc").asText("Unknown error");
                throw new PaymentGatewayException("PayOS returned error code: " + code + ", message: " + desc);
            }

            JsonNode dataNode = root.path("data");
            return new PaymentLinkResult(
                    command.orderCode(),
                    dataNode.path("checkoutUrl").asText(),
                    dataNode.path("qrCode").asText(),
                    dataNode.path("paymentLinkId").asText(),
                    dataNode.path("status").asText("PENDING")
            );
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to create PayOS payment link for orderCode: {}", command.orderCode(), e);
            throw new PaymentGatewayException("Failed to connect to PayOS gateway: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
        try {
            PayOSWebhookPayload payload = objectMapper.readValue(rawPayload, PayOSWebhookPayload.class);
            Map<String, Object> dataMap = payload.data() == null
                    ? Map.of()
                    : objectMapper.convertValue(payload.data(),
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            if (!PayOSSignatureUtils.verifyWebhookSignature(dataMap, payload.signature(), properties.getChecksumKey())) {
                throw new com.searchjob.payment.exception.InvalidSignatureException(
                        "PayOS webhook signature is invalid");
            }
            if (payload.data() == null || payload.data().orderCode() == null) {
                throw new PaymentGatewayException("PayOS webhook is missing orderCode");
            }
            return new PaymentWebhookNotification(
                    payload.data().orderCode(),
                    payload.data().amount() == null ? null : BigDecimal.valueOf(payload.data().amount()),
                    payload.data().reference(),
                    payload.data().paymentLinkId(),
                    "00".equals(payload.code())
            );
        } catch (com.searchjob.payment.exception.InvalidSignatureException e) {
            throw e;
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Malformed PayOS webhook payload", e);
        }
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
        if (isMockMode()) {
            return new PaymentLinkResult(
                    orderCode,
                    "https://pay.payos.vn/web/mock-" + orderCode,
                    "mock-qr",
                    "mock-link-id-" + orderCode,
                    "PENDING"
            );
        }

        try {
            String responseBody = restClient.get()
                    .uri("/v2/payment-requests/{orderCode}", orderCode)
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey())
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            String code = root.path("code").asText();
            if (!"00".equals(code)) {
                String desc = root.path("desc").asText("Unknown error");
                throw new PaymentGatewayException("PayOS returned error code: " + code + ", message: " + desc);
            }

            JsonNode dataNode = root.path("data");
            return new PaymentLinkResult(
                    orderCode,
                    dataNode.path("checkoutUrl").asText(),
                    dataNode.path("qrCode").asText(),
                    dataNode.path("paymentLinkId").asText(),
                    dataNode.path("status").asText()
            );
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to query PayOS payment link info for orderCode: {}", orderCode, e);
            throw new PaymentGatewayException("Failed to query PayOS: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        if (isMockMode()) {
            return true;
        }
        try {
            Map<String, String> body = new HashMap<>();
            body.put("cancellationReason", cancellationReason != null ? cancellationReason : "User requested cancellation");

            String responseBody = restClient.post()
                    .uri("/v2/payment-requests/{orderCode}/cancel", orderCode)
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey())
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            return "00".equals(root.path("code").asText());
        } catch (Exception e) {
            log.error("Failed to cancel PayOS payment link for orderCode: {}", orderCode, e);
            return false;
        }
    }

    private boolean isMockMode() {
        return properties.getClientId() == null || properties.getClientId().isBlank()
                || properties.getApiKey() == null || properties.getApiKey().isBlank()
                || properties.getChecksumKey() == null || properties.getChecksumKey().isBlank()
                || "mock".equalsIgnoreCase(properties.getClientId());
    }

    private String sanitizeDescription(String desc, long orderCode) {
        if (desc == null || desc.isBlank()) {
            return "DH" + orderCode;
        }
        // PayOS bank transfer memo allows max 25 alphanumeric chars
        String cleaned = desc.replaceAll("[^a-zA-Z0-9 ]", "").trim();
        if (cleaned.length() > 25) {
            cleaned = cleaned.substring(0, 25);
        }
        return cleaned.isEmpty() ? "DH" + orderCode : cleaned;
    }
}
