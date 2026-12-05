package com.searchjob.payment.adapter.out.gateway.zalopay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.GatewayResilienceExecutor;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.config.ZaloPayProperties;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/** Outbound gateway adapter integrating ZaloPay OpenAPI v2. */
@Component
public class ZaloPayAdapter implements PaymentGatewayPort {

    private static final DateTimeFormatter TRANSACTION_DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final ZoneId VIETNAM_TIME_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final ZaloPayProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final GatewayResilienceExecutor resilienceExecutor;

    public ZaloPayAdapter(ZaloPayProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildDefaultRestClient(properties), new GatewayResilienceExecutor());
    }

    public ZaloPayAdapter(ZaloPayProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this(properties, objectMapper, restClient, new GatewayResilienceExecutor());
    }

    @Autowired
    public ZaloPayAdapter(
            ZaloPayProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) GatewayResilienceExecutor resilienceExecutor) {
        this(properties, objectMapper, buildDefaultRestClient(properties), resilienceExecutor);
    }

    public ZaloPayAdapter(
            ZaloPayProperties properties,
            ObjectMapper objectMapper,
            RestClient restClient,
            GatewayResilienceExecutor resilienceExecutor) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.resilienceExecutor = resilienceExecutor != null ? resilienceExecutor : new GatewayResilienceExecutor();
    }

    private static RestClient buildDefaultRestClient(ZaloPayProperties properties) {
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
        return "ZALOPAY";
    }

    @Override
    public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
        requireCredentials();
        String appId = getAppId();
        long amount = command.amount().longValueExact();
        long appTime = System.currentTimeMillis();
        String appTransId = TRANSACTION_DATE.format(LocalDate.now(VIETNAM_TIME_ZONE)) + "_" + command.orderCode();
        String item = "[]";
        String embedData;
        try {
            embedData = objectMapper.writeValueAsString(Map.of("redirecturl", command.returnUrl()));
        } catch (Exception e) {
            throw new PaymentGatewayException("Unable to serialize ZaloPay redirect data", e);
        }
        String description = command.description() == null
                ? ""
                : command.description().substring(0, Math.min(command.description().length(), 100));
        String appUser = properties.getAppUser().trim();
        String key1 = properties.getKey1().trim();
        String signatureData = appId + "|" + appTransId + "|" + appUser
                + "|" + amount + "|" + appTime + "|" + embedData + "|" + item;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app_id", Integer.parseInt(appId));
        body.put("app_trans_id", appTransId);
        body.put("app_user", appUser);
        body.put("app_time", appTime);
        body.put("amount", amount);
        body.put("item", item);
        body.put("embed_data", embedData);
        body.put("description", description);
        body.put("bank_code", "");
        body.put("mac", PaymentSignatureUtils.hmacSha256(signatureData, key1));
        if (properties.getCallbackUrl() != null && !properties.getCallbackUrl().isBlank()) {
            body.put("callback_url", properties.getCallbackUrl().trim());
        }

        try {
            String raw = resilienceExecutor.execute("ZALOPAY", "createPaymentLink", () -> restClient.post()
                    .uri("/v2/create")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            if (root.path("return_code").asInt(-1) != 1) {
                throw new PaymentGatewayException("ZaloPay create payment failed: " + formatGatewayError(root));
            }
            return new PaymentLinkResult(
                    command.orderCode(),
                    root.path("order_url").asText(),
                    root.path("qr_code").asText(),
                    appTransId,
                    "PENDING",
                    null,
                    null,
                    root.path("zp_trans_token").asText(null)
            );
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to create ZaloPay payment: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
        requireCredentials();
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            String data = root.path("data").asText(null);
            String expected = PaymentSignatureUtils.hmacSha256(data, properties.getKey2().trim());
            if (!PaymentSignatureUtils.matches(expected, root.path("mac").asText(null))) {
                throw new InvalidSignatureException("ZaloPay webhook signature is invalid");
            }

            JsonNode payload = objectMapper.readTree(data);
            if (!getAppId().equals(payload.path("app_id").asText())) {
                throw new PaymentGatewayException("ZaloPay callback app_id does not match configuration");
            }
            String appTransId = payload.path("app_trans_id").asText();
            int separator = appTransId.indexOf('_');
            if (separator < 0 || separator == appTransId.length() - 1) {
                throw new PaymentGatewayException("ZaloPay callback has an invalid app_trans_id");
            }
            long orderCode = Long.parseLong(appTransId.substring(separator + 1));
            long serverTimeMs = payload.path("server_time").asLong(0L);
            Instant eventTimestamp = serverTimeMs > 0 ? Instant.ofEpochMilli(serverTimeMs) : null;
            return new PaymentWebhookNotification(
                    orderCode,
                    new BigDecimal(payload.path("amount").asText()),
                    payload.path("zp_trans_id").asText(""),
                    appTransId,
                    true,
                    eventTimestamp
            );
        } catch (InvalidSignatureException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Malformed ZaloPay webhook payload", e);
        }
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
        String appTransId = TRANSACTION_DATE.format(LocalDate.now(VIETNAM_TIME_ZONE)) + "_" + orderCode;
        return getPaymentLinkInfo(orderCode, appTransId);
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode, String appTransId) {
        requireCredentials();
        String appId = getAppId();
        String key1 = properties.getKey1().trim();
        String signatureData = appId + "|" + appTransId + "|" + key1;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app_id", Integer.parseInt(appId));
        body.put("app_trans_id", appTransId);
        body.put("mac", PaymentSignatureUtils.hmacSha256(signatureData, key1));
        try {
            String raw = resilienceExecutor.execute("ZALOPAY", "queryPayment", () -> restClient.post()
                    .uri("/v2/query")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            String status = root.path("return_code").asInt(-1) == 1 ? "PAID" : "PENDING";
            long zpTransId = root.path("zp_trans_id").asLong(0L);
            String providerTxnId = zpTransId > 0 ? Long.toString(zpTransId) : null;
            BigDecimal paidAmount = root.hasNonNull("amount") && !root.path("amount").asText().isBlank()
                    ? new BigDecimal(root.path("amount").asText())
                    : null;
            return new PaymentLinkResult(orderCode, "", "", appTransId, status, providerTxnId, paidAmount);
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to query ZaloPay payment: " + e.getMessage(), e);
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
            throw new PaymentGatewayException("ZaloPay zp_trans_id is required to process refund");
        }
        String appId = getAppId();
        long amount = command.amount().longValueExact();
        long timestamp = System.currentTimeMillis();
        String uid = timestamp + "" + command.orderCode();
        String mRefundId = TRANSACTION_DATE.format(LocalDate.now(VIETNAM_TIME_ZONE))
                + "_" + appId + "_" + uid.substring(Math.max(0, uid.length() - 10));
        String description = command.reason() == null
                ? "Hoan tien don hang " + command.orderCode()
                : command.reason().substring(0, Math.min(command.reason().length(), 100));
        String zpTransId = command.providerTransactionId().trim();

        String hmacInput = appId + "|" + zpTransId + "|" + amount + "|" + description + "|" + timestamp;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app_id", Integer.parseInt(appId));
        body.put("m_refund_id", mRefundId);
        body.put("zp_trans_id", zpTransId);
        body.put("amount", amount);
        body.put("timestamp", timestamp);
        body.put("description", description);
        body.put("mac", PaymentSignatureUtils.hmacSha256(hmacInput, properties.getKey1().trim()));

        try {
            String raw = resilienceExecutor.execute("ZALOPAY", "refundPayment", () -> restClient.post()
                    .uri("/v2/refund")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            int returnCode = root.path("return_code").asInt(-1);
            String returnMessage = root.path("return_message").asText("unknown provider error");
            String refundId = root.path("refund_id").asText(mRefundId);
            if (returnCode == 1) {
                return RefundResult.completed(refundId, returnMessage, raw);
            }
            if (returnCode == 3) {
                return RefundResult.pendingProvider(refundId, returnMessage, raw);
            }
            throw new PaymentGatewayException("ZaloPay refund failed: " + formatGatewayError(root));
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to refund ZaloPay payment: " + e.getMessage(), e);
        }
    }

    private static String formatGatewayError(JsonNode root) {
        String message = root.path("return_message").asText("unknown provider error");
        String subMessage = root.path("sub_return_message").asText("");
        if (!subMessage.isBlank()) {
            int subCode = root.path("sub_return_code").asInt(0);
            return message + " (sub_return_code=" + subCode + ": " + subMessage + ")";
        }
        return message;
    }

    private void requireCredentials() {
        if (properties.getAppId().isBlank() || properties.getKey1().isBlank() || properties.getKey2().isBlank()) {
            throw new PaymentGatewayException("ZaloPay credentials are not configured");
        }
        getAppId();
    }

    private String getAppId() {
        try {
            return Integer.toString(Integer.parseInt(properties.getAppId().trim()));
        } catch (NumberFormatException e) {
            throw new PaymentGatewayException("ZaloPay app id must be numeric", e);
        }
    }
}
