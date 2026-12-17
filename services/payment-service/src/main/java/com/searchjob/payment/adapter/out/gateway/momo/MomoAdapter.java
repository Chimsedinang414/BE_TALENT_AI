package com.searchjob.payment.adapter.out.gateway.momo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Outbound gateway adapter integrating MoMo Wallet v2 APIs. */
@Component
public class MomoAdapter implements PaymentGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(MomoAdapter.class);

    private final MomoProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final GatewayResilienceExecutor resilienceExecutor;
    private final DemoCheckoutTokenHelper demoCheckoutTokenHelper;

    public MomoAdapter(MomoProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildDefaultRestClient(properties), new GatewayResilienceExecutor(), null);
    }

    public MomoAdapter(MomoProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this(properties, objectMapper, restClient, new GatewayResilienceExecutor(), null);
    }

    public MomoAdapter(
            MomoProperties properties,
            ObjectMapper objectMapper,
            DemoCheckoutTokenHelper demoCheckoutTokenHelper) {
        this(properties, objectMapper, buildDefaultRestClient(properties), new GatewayResilienceExecutor(), demoCheckoutTokenHelper);
    }

    @Autowired
    public MomoAdapter(
            MomoProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) GatewayResilienceExecutor resilienceExecutor,
            @Autowired(required = false) DemoCheckoutTokenHelper demoCheckoutTokenHelper) {
        this(properties, objectMapper, buildDefaultRestClient(properties), resilienceExecutor, demoCheckoutTokenHelper);
    }

    public MomoAdapter(
            MomoProperties properties,
            ObjectMapper objectMapper,
            RestClient restClient,
            GatewayResilienceExecutor resilienceExecutor) {
        this(properties, objectMapper, restClient, resilienceExecutor, null);
    }

    public MomoAdapter(
            MomoProperties properties,
            ObjectMapper objectMapper,
            RestClient restClient,
            GatewayResilienceExecutor resilienceExecutor,
            DemoCheckoutTokenHelper demoCheckoutTokenHelper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.resilienceExecutor = resilienceExecutor != null ? resilienceExecutor : new GatewayResilienceExecutor();
        this.demoCheckoutTokenHelper = demoCheckoutTokenHelper;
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
        if (demoCheckoutTokenHelper != null && demoCheckoutTokenHelper.isEnabled()) {
            String demoCheckoutUrl = demoCheckoutTokenHelper.buildCheckoutUrl(
                    command.orderCode(), command.amount(), command.returnUrl(), command.cancelUrl());
            String demoScanUrl = demoCheckoutTokenHelper.buildScanUrl(
                    command.orderCode(), command.amount(), command.returnUrl(), command.cancelUrl());
            String demoQrImageUrl = demoCheckoutTokenHelper.buildQrImageUrl(demoScanUrl);

            // Avoid logging demoCheckoutUrl because it contains a signed checkout token.
            log.info("Generated demo MoMo checkout link for orderCode={}", command.orderCode());

            return new PaymentLinkResult(
                    command.orderCode(),
                    demoCheckoutUrl,
                    demoQrImageUrl,
                    "momo-demo-" + command.orderCode(),
                    "PENDING"
            );
        }

        requireCredentials();
        String ipnUrl = properties.getIpnUrl().trim();
        if (ipnUrl.isBlank()) {
            throw new PaymentGatewayException("MoMo IPN URL must be configured before creating payments");
        }

        String partnerCode = properties.getPartnerCode().trim();
        String accessKey = properties.getAccessKey().trim();
        String secretKey = properties.getSecretKey().trim();
        long amount = command.amount().longValueExact();
        String orderId = command.orderCode().toString();
        String requestId = orderId;
        String requestType = "captureWallet";
        String extraData = "";
        String description = command.description() == null ? "" : command.description();
        String signatureData = "accessKey=" + accessKey
                + "&amount=" + amount
                + "&extraData=" + extraData
                + "&ipnUrl=" + ipnUrl
                + "&orderId=" + orderId
                + "&orderInfo=" + description
                + "&partnerCode=" + partnerCode
                + "&redirectUrl=" + command.returnUrl()
                + "&requestId=" + requestId
                + "&requestType=" + requestType;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", partnerCode);
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("orderId", orderId);
        body.put("orderInfo", description);
        body.put("redirectUrl", command.returnUrl());
        body.put("ipnUrl", ipnUrl);
        body.put("requestType", requestType);
        body.put("extraData", extraData);
        body.put("lang", "vi");
        body.put("signature", PaymentSignatureUtils.hmacSha256(signatureData, secretKey));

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
        } catch (RestClientResponseException e) {
            throw new PaymentGatewayException("Failed to create MoMo payment: " + extractGatewayErrorMessage(e), e);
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
        if (demoCheckoutTokenHelper != null && demoCheckoutTokenHelper.isEnabled()) {
            String demoCheckoutUrl = demoCheckoutTokenHelper.buildCheckoutUrl(orderCode, BigDecimal.ZERO);
            return new PaymentLinkResult(orderCode, demoCheckoutUrl, "", "momo-demo-" + orderCode, "PENDING");
        }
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
        if (demoCheckoutTokenHelper != null && demoCheckoutTokenHelper.isEnabled()) {
            log.info("Cancelled demo MoMo payment link for orderCode: {}, reason: {}", orderCode, cancellationReason);
            return true;
        }
        return false;
    }

    private String extractGatewayErrorMessage(RestClientResponseException ex) {
        String responseBody = ex.getResponseBodyAsString();
        if (!responseBody.isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(responseBody);
                String message = root.path("message").asText("");
                if (!message.isBlank()) {
                    int resultCode = root.path("resultCode").asInt(-1);
                    return ex.getStatusCode().value() + " (resultCode=" + resultCode + ": " + message + ")";
                }
            } catch (Exception ignored) {
                // Fall back to standard RestClient error message when body is HTML (e.g. WAF 403).
            }
        }
        return ex.getMessage();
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
