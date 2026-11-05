package com.searchjob.payment.gateway.momo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.config.MomoProperties;
import com.searchjob.payment.exception.InvalidSignatureException;
import com.searchjob.payment.exception.PaymentGatewayException;
import com.searchjob.payment.gateway.PaymentGatewayPort;
import com.searchjob.payment.gateway.PaymentLinkCommand;
import com.searchjob.payment.gateway.PaymentLinkResult;
import com.searchjob.payment.gateway.PaymentSignatureUtils;
import com.searchjob.payment.gateway.PaymentWebhookNotification;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class MomoAdapter implements PaymentGatewayPort {

    private final MomoProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public MomoAdapter(MomoProperties properties, ObjectMapper objectMapper) {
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
        return "MOMO";
    }

    @Override
    public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
        requireCredentials();
        if (properties.getIpnUrl().isBlank()) {
            throw new PaymentGatewayException("MoMo IPN URL must be configured before creating payments");
        }

        long amount = command.amount().longValueExact();
        String orderId = command.orderCode().toString();
        String requestId = orderId;
        String requestType = "captureWallet";
        String extraData = "";
        String description = command.description() == null ? "" : command.description();
        String signatureData = "accessKey=" + properties.getAccessKey()
                + "&amount=" + amount
                + "&extraData=" + extraData
                + "&ipnUrl=" + properties.getIpnUrl()
                + "&orderId=" + orderId
                + "&orderInfo=" + description
                + "&partnerCode=" + properties.getPartnerCode()
                + "&redirectUrl=" + command.returnUrl()
                + "&requestId=" + requestId
                + "&requestType=" + requestType;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", properties.getPartnerCode());
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("orderId", orderId);
        body.put("orderInfo", description);
        body.put("redirectUrl", command.returnUrl());
        body.put("ipnUrl", properties.getIpnUrl());
        body.put("requestType", requestType);
        body.put("extraData", extraData);
        body.put("lang", "vi");
        body.put("signature", PaymentSignatureUtils.hmacSha256(signatureData, properties.getSecretKey()));

        try {
            JsonNode root = objectMapper.readTree(restClient.post()
                    .uri("/v2/gateway/api/create")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            if (root.path("resultCode").asInt(-1) != 0) {
                throw new PaymentGatewayException("MoMo create payment failed: "
                        + root.path("message").asText("unknown provider error"));
            }
            return new PaymentLinkResult(
                    command.orderCode(),
                    root.path("payUrl").asText(),
                    root.path("qrCodeUrl").asText(root.path("qrCode").asText()),
                    orderId,
                    "PENDING"
            );
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to create MoMo payment: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
        requireCredentials();
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            String expected = PaymentSignatureUtils.hmacSha256(momoCallbackData(root), properties.getSecretKey());
            if (!PaymentSignatureUtils.matches(expected, root.path("signature").asText(null))) {
                throw new InvalidSignatureException("MoMo webhook signature is invalid");
            }
            if (!properties.getPartnerCode().equals(root.path("partnerCode").asText())) {
                throw new PaymentGatewayException("MoMo webhook partnerCode does not match configuration");
            }
            long orderCode = Long.parseLong(root.path("orderId").asText());
            int resultCode = root.path("resultCode").asInt(-1);
            long transactionId = root.path("transId").asLong();
            return new PaymentWebhookNotification(
                    orderCode,
                    new BigDecimal(root.path("amount").asText()),
                    transactionId > 0 ? Long.toString(transactionId) : "",
                    root.path("orderId").asText(),
                    resultCode == 0
            );
        } catch (InvalidSignatureException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Malformed MoMo webhook payload", e);
        }
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
        requireCredentials();
        String orderId = orderCode.toString();
        String requestId = "query-" + orderId;
        String data = "accessKey=" + properties.getAccessKey()
                + "&orderId=" + orderId
                + "&partnerCode=" + properties.getPartnerCode()
                + "&requestId=" + requestId;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", properties.getPartnerCode());
        body.put("requestId", requestId);
        body.put("orderId", orderId);
        body.put("lang", "vi");
        body.put("signature", PaymentSignatureUtils.hmacSha256(data, properties.getSecretKey()));
        try {
            JsonNode root = objectMapper.readTree(restClient.post()
                    .uri("/v2/gateway/api/query")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            int resultCode = root.path("resultCode").asInt(-1);
            return new PaymentLinkResult(orderCode, "", "", orderId,
                    resultCode == 0 ? "PAID" : "PENDING");
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to query MoMo payment: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        return false;
    }

    private String momoCallbackData(JsonNode payload) {
        return "accessKey=" + properties.getAccessKey()
                + "&amount=" + payload.path("amount").asText()
                + "&extraData=" + payload.path("extraData").asText()
                + "&message=" + payload.path("message").asText()
                + "&orderId=" + payload.path("orderId").asText()
                + "&orderInfo=" + payload.path("orderInfo").asText()
                + "&orderType=" + payload.path("orderType").asText()
                + "&partnerCode=" + payload.path("partnerCode").asText()
                + "&payType=" + payload.path("payType").asText()
                + "&requestId=" + payload.path("requestId").asText()
                + "&responseTime=" + payload.path("responseTime").asText()
                + "&resultCode=" + payload.path("resultCode").asText()
                + "&transId=" + payload.path("transId").asText();
    }

    private void requireCredentials() {
        if (properties.getPartnerCode().isBlank() || properties.getAccessKey().isBlank()
                || properties.getSecretKey().isBlank()) {
            throw new PaymentGatewayException("MoMo credentials are not configured");
        }
    }
}
