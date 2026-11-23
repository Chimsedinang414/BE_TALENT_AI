package com.searchjob.payment.gateway.zalopay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.config.ZaloPayProperties;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class ZaloPayAdapter implements PaymentGatewayPort {

    private static final DateTimeFormatter TRANSACTION_DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final ZoneId VIETNAM_TIME_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final ZaloPayProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public ZaloPayAdapter(ZaloPayProperties properties, ObjectMapper objectMapper) {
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
        String signatureData = appId + "|" + appTransId + "|" + properties.getAppUser()
                + "|" + amount + "|" + appTime + "|" + embedData + "|" + item;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app_id", Integer.parseInt(appId));
        body.put("app_trans_id", appTransId);
        body.put("app_user", properties.getAppUser());
        body.put("app_time", appTime);
        body.put("amount", amount);
        body.put("item", item);
        body.put("embed_data", embedData);
        body.put("description", description);
        body.put("bank_code", "");
        body.put("mac", PaymentSignatureUtils.hmacSha256(signatureData, properties.getKey1()));
        if (properties.getCallbackUrl() != null && !properties.getCallbackUrl().isBlank()) {
            body.put("callback_url", properties.getCallbackUrl().trim());
        }

        try {
            JsonNode root = objectMapper.readTree(restClient.post()
                    .uri("/v2/create")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            if (root.path("return_code").asInt(-1) != 1) {
                throw new PaymentGatewayException("ZaloPay create payment failed: "
                        + root.path("return_message").asText("unknown provider error"));
            }
            return new PaymentLinkResult(
                    command.orderCode(),
                    root.path("order_url").asText(),
                    root.path("qr_code").asText(),
                    appTransId,
                    "PENDING"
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
            String expected = PaymentSignatureUtils.hmacSha256(data, properties.getKey2());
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
            return new PaymentWebhookNotification(
                    orderCode,
                    new BigDecimal(payload.path("amount").asText()),
                    payload.path("zp_trans_id").asText(""),
                    appTransId,
                    true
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
        String signatureData = appId + "|" + appTransId + "|" + properties.getKey1();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app_id", Integer.parseInt(appId));
        body.put("app_trans_id", appTransId);
        body.put("mac", PaymentSignatureUtils.hmacSha256(signatureData, properties.getKey1()));
        try {
            JsonNode root = objectMapper.readTree(restClient.post()
                    .uri("/v2/query")
                    .body(body)
                    .retrieve()
                    .body(String.class));
            String status = root.path("return_code").asInt(-1) == 1 ? "PAID" : "PENDING";
            return new PaymentLinkResult(orderCode, "", "", appTransId, status);
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to query ZaloPay payment: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        return false;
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
