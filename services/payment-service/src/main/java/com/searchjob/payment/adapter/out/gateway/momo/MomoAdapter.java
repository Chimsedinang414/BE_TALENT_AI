package com.searchjob.payment.adapter.out.gateway.momo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.GatewayResilienceExecutor;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.config.MomoProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import com.searchjob.payment.domain.model.RefundCommand;
import com.searchjob.payment.domain.model.RefundResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Outbound gateway adapter integrating MoMo Wallet v2 APIs. */
@Component
public class MomoAdapter implements PaymentGatewayPort {

    private final MomoProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final GatewayResilienceExecutor resilienceExecutor;

    public MomoAdapter(MomoProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildDefaultRestClient(properties), new GatewayResilienceExecutor());
    }

    public MomoAdapter(MomoProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this(properties, objectMapper, restClient, new GatewayResilienceExecutor());
    }

    @Autowired
    public MomoAdapter(
            MomoProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) GatewayResilienceExecutor resilienceExecutor) {
        this(properties, objectMapper, buildDefaultRestClient(properties), resilienceExecutor);
    }

    public MomoAdapter(
            MomoProperties properties,
            ObjectMapper objectMapper,
            RestClient restClient,
            GatewayResilienceExecutor resilienceExecutor) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.resilienceExecutor = resilienceExecutor != null ? resilienceExecutor : new GatewayResilienceExecutor();
    }

    private static RestClient buildDefaultRestClient(MomoProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder()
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
            String raw = resilienceExecutor.execute("MOMO", "createPaymentLink", () -> restClient.post()
                    .uri("/v2/gateway/api/create")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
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
            long responseTimeMs = root.path("responseTime").asLong(0L);
            Instant eventTimestamp = responseTimeMs > 0 ? Instant.ofEpochMilli(responseTimeMs) : null;
            return new PaymentWebhookNotification(
                    orderCode,
                    new BigDecimal(root.path("amount").asText()),
                    transactionId > 0 ? Long.toString(transactionId) : "",
                    root.path("orderId").asText(),
                    resultCode == 0,
                    eventTimestamp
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
            String raw = resilienceExecutor.execute("MOMO", "queryPayment", () -> restClient.post()
                    .uri("/v2/gateway/api/query")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            int resultCode = root.path("resultCode").asInt(-1);
            long transId = root.path("transId").asLong(0L);
            String providerTxnId = transId > 0 ? Long.toString(transId) : null;
            BigDecimal paidAmount = root.hasNonNull("amount") && !root.path("amount").asText().isBlank()
                    ? new BigDecimal(root.path("amount").asText())
                    : null;
            return new PaymentLinkResult(orderCode, "", "", orderId,
                    resultCode == 0 ? "PAID" : "PENDING",
                    providerTxnId,
                    paidAmount);
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to query MoMo payment: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        return false;
    }

    @Override
    public RefundResult refundPayment(RefundCommand command) {
        requireCredentials();
        if (command.providerTransactionId() == null || command.providerTransactionId().isBlank()) {
            throw new PaymentGatewayException("MoMo transId is required to process refund");
        }
        long transId;
        try {
            transId = Long.parseLong(command.providerTransactionId().trim());
        } catch (NumberFormatException e) {
            throw new PaymentGatewayException("Invalid MoMo transId for refund: " + command.providerTransactionId(), e);
        }

        long amount = command.amount().longValueExact();
        String refundOrderId = command.refundReference() != null && !command.refundReference().isBlank()
                ? command.refundReference()
                : "refund-" + command.orderCode() + "-" + System.currentTimeMillis();
        String requestId = refundOrderId;
        String description = command.reason() == null ? "Hoan tien don hang " + command.orderCode() : command.reason();

        String signatureData = "accessKey=" + properties.getAccessKey()
                + "&amount=" + amount
                + "&description=" + description
                + "&orderId=" + refundOrderId
                + "&partnerCode=" + properties.getPartnerCode()
                + "&requestId=" + requestId
                + "&transId=" + transId;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", properties.getPartnerCode());
        body.put("orderId", refundOrderId);
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("transId", transId);
        body.put("lang", "vi");
        body.put("description", description);
        body.put("signature", PaymentSignatureUtils.hmacSha256(signatureData, properties.getSecretKey()));

        try {
            String raw = resilienceExecutor.execute("MOMO", "refundPayment", () -> restClient.post()
                    .uri("/v2/gateway/api/refund")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            int resultCode = root.path("resultCode").asInt(-1);
            String message = root.path("message").asText("unknown provider error");
            if (resultCode != 0) {
                throw new PaymentGatewayException("MoMo refund failed: " + message);
            }
            String providerRefundId = root.path("transId").asText(refundOrderId);
            return RefundResult.completed(providerRefundId, message, raw);
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to refund MoMo payment: " + e.getMessage(), e);
        }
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
