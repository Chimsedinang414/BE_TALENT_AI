package com.searchjob.payment.adapter.out.gateway.vnpay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.adapter.out.gateway.GatewayResilienceExecutor;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.config.VnpayProperties;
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
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Outbound gateway adapter integrating VNPay v2.1.0 hosted checkout, IPN/Return verification, querydr, and refund APIs. */
@Component
public class VnpayAdapter implements PaymentGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(VnpayAdapter.class);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VNPAY_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(VIETNAM_ZONE);
    private static final BigDecimal VNPAY_AMOUNT_MULTIPLIER = BigDecimal.valueOf(100);
    private static final String DEFAULT_VERSION = "2.1.0";
    private static final String DEFAULT_ORDER_TYPE = "other";
    private static final String DEFAULT_LOCALE = "vn";
    private static final String DEFAULT_IP = "127.0.0.1";
    private static final String FULL_REFUND_TYPE = "02";

    private final VnpayProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final GatewayResilienceExecutor resilienceExecutor;
    private final DemoCheckoutTokenHelper demoCheckoutTokenHelper;
    private final Clock clock;

    public VnpayAdapter(VnpayProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildDefaultRestClient(), new GatewayResilienceExecutor(), null, Clock.systemUTC());
    }

    public VnpayAdapter(VnpayProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this(properties, objectMapper, restClient, new GatewayResilienceExecutor(), null, Clock.systemUTC());
    }

    public VnpayAdapter(
            VnpayProperties properties,
            ObjectMapper objectMapper,
            DemoCheckoutTokenHelper demoCheckoutTokenHelper) {
        this(properties, objectMapper, buildDefaultRestClient(), new GatewayResilienceExecutor(),
                demoCheckoutTokenHelper, Clock.systemUTC());
    }

    @Autowired
    public VnpayAdapter(
            VnpayProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) GatewayResilienceExecutor resilienceExecutor,
            @Autowired(required = false) DemoCheckoutTokenHelper demoCheckoutTokenHelper) {
        this(properties, objectMapper, buildDefaultRestClient(), resilienceExecutor,
                demoCheckoutTokenHelper, Clock.systemUTC());
    }

    public VnpayAdapter(
            VnpayProperties properties,
            ObjectMapper objectMapper,
            RestClient restClient,
            GatewayResilienceExecutor resilienceExecutor,
            DemoCheckoutTokenHelper demoCheckoutTokenHelper,
            Clock clock) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.resilienceExecutor = resilienceExecutor != null ? resilienceExecutor : new GatewayResilienceExecutor();
        this.demoCheckoutTokenHelper = demoCheckoutTokenHelper;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    private static RestClient buildDefaultRestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public String getProviderName() {
        return "VNPAY";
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
            log.info("Generated demo VNPay checkout link for orderCode={}", command.orderCode());

            return new PaymentLinkResult(
                    command.orderCode(),
                    demoCheckoutUrl,
                    demoQrImageUrl,
                    "vnpay-demo-" + command.orderCode(),
                    "PENDING"
            );
        }

        requireCredentials();
        String returnUrl = resolveReturnUrl(command.returnUrl());
        if (!hasText(returnUrl)) {
            throw new PaymentGatewayException("VNPay returnUrl must be provided or configured");
        }

        Instant now = clock.instant();
        int expiryMinutes = properties.getOrderExpiryMinutes() > 0 ? properties.getOrderExpiryMinutes() : 15;
        long vnpAmount = command.amount().multiply(VNPAY_AMOUNT_MULTIPLIER).longValueExact();
        String orderCode = String.valueOf(command.orderCode());

        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Version", resolveOrDefault(properties.getVersion(), DEFAULT_VERSION));
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", properties.getTmnCode().trim());
        params.put("vnp_Amount", String.valueOf(vnpAmount));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_TxnRef", orderCode);
        params.put("vnp_OrderInfo", sanitizeOrderInfo(command.description(), command.orderCode()));
        params.put("vnp_OrderType", resolveOrDefault(properties.getOrderType(), DEFAULT_ORDER_TYPE));
        params.put("vnp_Locale", resolveOrDefault(properties.getLocale(), DEFAULT_LOCALE));
        params.put("vnp_ReturnUrl", returnUrl);
        params.put("vnp_IpAddr", resolveOrDefault(properties.getDefaultIpAddr(), DEFAULT_IP));
        params.put("vnp_CreateDate", VNPAY_TIME_FORMAT.format(now));
        params.put("vnp_ExpireDate", VNPAY_TIME_FORMAT.format(now.plusSeconds(expiryMinutes * 60L)));

        String hashData = buildSignedQueryString(params);
        String secureHash = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret().trim());
        String basePayUrl = properties.getPayUrl().trim();
        String separator = basePayUrl.contains("?") ? "&" : "?";
        String checkoutUrl = basePayUrl + separator + hashData + "&vnp_SecureHash=" + secureHash;

        log.info("Generated VNPay checkout URL for orderCode={}", command.orderCode());
        return new PaymentLinkResult(
                command.orderCode(),
                checkoutUrl,
                "",
                orderCode,
                "PENDING"
        );
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
        requireCredentials();
        if (!hasText(rawPayload)) {
            throw new InvalidSignatureException("VNPay callback payload is empty");
        }

        Map<String, String> params = parseParams(rawPayload.trim());
        String receivedHash = params.get("vnp_SecureHash");
        if (!hasText(receivedHash)) {
            throw new InvalidSignatureException("Missing vnp_SecureHash in VNPay callback");
        }

        Map<String, String> signableParams = new TreeMap<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if ("vnp_SecureHash".equalsIgnoreCase(key) || "vnp_SecureHashType".equalsIgnoreCase(key)) {
                continue;
            }
            if (hasText(key) && hasText(value)) {
                signableParams.put(key, value);
            }
        }

        String hashData = buildSignedQueryString(signableParams);
        String expectedHash = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret().trim());
        if (!PaymentSignatureUtils.matches(expectedHash, receivedHash.trim())) {
            throw new InvalidSignatureException("VNPay webhook signature is invalid");
        }

        String tmnCode = params.get("vnp_TmnCode");
        if (!properties.getTmnCode().trim().equals(tmnCode)) {
            throw new PaymentGatewayException("VNPay webhook vnp_TmnCode does not match configuration");
        }

        try {
            String txnRef = params.get("vnp_TxnRef");
            if (!hasText(txnRef)) {
                throw new PaymentGatewayException("Missing vnp_TxnRef in VNPay callback");
            }
            long orderCode = Long.parseLong(txnRef.trim());

            String rawAmount = params.get("vnp_Amount");
            if (!hasText(rawAmount)) {
                throw new PaymentGatewayException("Missing vnp_Amount in VNPay callback");
            }
            BigDecimal amount = parseVnpayAmount(rawAmount.trim());

            String responseCode = params.getOrDefault("vnp_ResponseCode", "");
            String transactionStatus = params.get("vnp_TransactionStatus");
            boolean successful = "00".equals(responseCode)
                    && (!hasText(transactionStatus) || "00".equals(transactionStatus));

            String transactionNo = params.getOrDefault("vnp_TransactionNo", "").trim();
            Instant payTimestamp = parseVnpayTimestamp(params.get("vnp_PayDate"));

            return new PaymentWebhookNotification(
                    orderCode,
                    amount,
                    transactionNo,
                    txnRef.trim(),
                    successful,
                    payTimestamp
            );
        } catch (InvalidSignatureException | PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Malformed VNPay webhook payload", e);
        }
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
        if (demoCheckoutTokenHelper != null && demoCheckoutTokenHelper.isEnabled()) {
            String demoCheckoutUrl = demoCheckoutTokenHelper.buildCheckoutUrl(orderCode, BigDecimal.ZERO);
            return new PaymentLinkResult(orderCode, demoCheckoutUrl, "", "vnpay-demo-" + orderCode, "PENDING");
        }

        requireCredentials();
        if (!hasText(properties.getApiUrl())) {
            throw new PaymentGatewayException("VNPay API URL is not configured");
        }

        Instant now = clock.instant();
        String requestId = generateRequestId();
        String version = resolveOrDefault(properties.getVersion(), DEFAULT_VERSION);
        String command = "querydr";
        String tmnCode = properties.getTmnCode().trim();
        String txnRef = String.valueOf(orderCode);
        String transactionDate = VNPAY_TIME_FORMAT.format(now);
        String createDate = VNPAY_TIME_FORMAT.format(now);
        String ipAddr = resolveOrDefault(properties.getDefaultIpAddr(), DEFAULT_IP);
        String orderInfo = "Query order " + orderCode;

        String hashData = String.join("|",
                requestId, version, command, tmnCode, txnRef, transactionDate, createDate, ipAddr, orderInfo);
        String secureHash = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret().trim());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vnp_RequestId", requestId);
        body.put("vnp_Version", version);
        body.put("vnp_Command", command);
        body.put("vnp_TmnCode", tmnCode);
        body.put("vnp_TxnRef", txnRef);
        body.put("vnp_OrderInfo", orderInfo);
        body.put("vnp_TransactionDate", transactionDate);
        body.put("vnp_CreateDate", createDate);
        body.put("vnp_IpAddr", ipAddr);
        body.put("vnp_SecureHash", secureHash);

        try {
            String raw = resilienceExecutor.execute("VNPAY", "queryPayment", () -> restClient.post()
                    .uri(properties.getApiUrl().trim())
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            String responseCode = root.path("vnp_ResponseCode").asText("");
            String transactionStatus = root.path("vnp_TransactionStatus").asText("");
            boolean paid = "00".equals(responseCode) && "00".equals(transactionStatus);

            String providerTxnId = root.path("vnp_TransactionNo").asText("");
            String rawAmount = root.path("vnp_Amount").asText("");
            BigDecimal paidAmount = hasText(rawAmount) ? parseVnpayAmount(rawAmount.trim()) : null;

            return new PaymentLinkResult(
                    orderCode,
                    "",
                    "",
                    txnRef,
                    paid ? "PAID" : "PENDING",
                    hasText(providerTxnId) ? providerTxnId : null,
                    paidAmount
            );
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (RestClientResponseException e) {
            throw new PaymentGatewayException("Failed to query VNPay payment: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to query VNPay payment: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        if (demoCheckoutTokenHelper != null && demoCheckoutTokenHelper.isEnabled()) {
            log.info("Cancelled demo VNPay payment link for orderCode: {}, reason: {}", orderCode, cancellationReason);
            return true;
        }
        // VNPay hosted checkout links expire automatically via vnp_ExpireDate.
        return false;
    }

    @Override
    public RefundResult refundPayment(RefundCommand command) {
        requireCredentials();
        if (!hasText(properties.getApiUrl())) {
            throw new PaymentGatewayException("VNPay API URL is not configured");
        }

        Instant now = clock.instant();
        String requestId = hasText(command.refundReference())
                ? command.refundReference().trim()
                : generateRequestId();
        String version = resolveOrDefault(properties.getVersion(), DEFAULT_VERSION);
        String vnpCommand = "refund";
        String tmnCode = properties.getTmnCode().trim();
        String txnRef = String.valueOf(command.orderCode());
        long vnpAmount = command.amount().multiply(VNPAY_AMOUNT_MULTIPLIER).longValueExact();
        String transactionNo = hasText(command.providerTransactionId())
                ? command.providerTransactionId().trim()
                : "0";
        String transactionDate = VNPAY_TIME_FORMAT.format(now);
        String createBy = "admin";
        String createDate = VNPAY_TIME_FORMAT.format(now);
        String ipAddr = resolveOrDefault(properties.getDefaultIpAddr(), DEFAULT_IP);
        String orderInfo = sanitizeOrderInfo(command.reason(), command.orderCode());

        String hashData = String.join("|",
                requestId, version, vnpCommand, tmnCode, FULL_REFUND_TYPE, txnRef,
                String.valueOf(vnpAmount), transactionNo, transactionDate, createBy, createDate, ipAddr, orderInfo);
        String secureHash = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret().trim());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vnp_RequestId", requestId);
        body.put("vnp_Version", version);
        body.put("vnp_Command", vnpCommand);
        body.put("vnp_TmnCode", tmnCode);
        body.put("vnp_TransactionType", FULL_REFUND_TYPE);
        body.put("vnp_TxnRef", txnRef);
        body.put("vnp_Amount", vnpAmount);
        body.put("vnp_TransactionNo", transactionNo);
        body.put("vnp_TransactionDate", transactionDate);
        body.put("vnp_CreateBy", createBy);
        body.put("vnp_CreateDate", createDate);
        body.put("vnp_IpAddr", ipAddr);
        body.put("vnp_OrderInfo", orderInfo);
        body.put("vnp_SecureHash", secureHash);

        try {
            String raw = resilienceExecutor.execute("VNPAY", "refundPayment", () -> restClient.post()
                    .uri(properties.getApiUrl().trim())
                    .body(body)
                    .retrieve()
                    .body(String.class));
            JsonNode root = objectMapper.readTree(raw);
            String responseCode = root.path("vnp_ResponseCode").asText("");
            String message = root.path("vnp_Message").asText("unknown provider error");
            if (!"00".equals(responseCode)) {
                throw new PaymentGatewayException("VNPay refund failed (code=" + responseCode + "): " + message);
            }
            String providerRefundId = root.path("vnp_TransactionNo").asText(requestId);
            return RefundResult.completed(providerRefundId, message, raw);
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentGatewayException("Failed to refund VNPay payment: " + e.getMessage(), e);
        }
    }

    /** Builds sorted VNPay v2.1.0 URL-encoded query/hash string (key=encodedValue joined by &). */
    public static String buildSignedQueryString(Map<String, String> sortedParams) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (!hasText(key) || !hasText(value)) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private Map<String, String> parseParams(String rawPayload) {
        Map<String, String> params = new TreeMap<>();
        if (rawPayload.startsWith("{")) {
            try {
                JsonNode root = objectMapper.readTree(rawPayload);
                if (!root.isObject()) {
                    throw new PaymentGatewayException("VNPay JSON payload must be an object");
                }
                Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> field = fields.next();
                    JsonNode node = field.getValue();
                    if (node != null && !node.isNull()) {
                        params.put(field.getKey(), node.asText());
                    }
                }
                return params;
            } catch (PaymentGatewayException e) {
                throw e;
            } catch (Exception e) {
                throw new PaymentGatewayException("Malformed VNPay JSON callback payload", e);
            }
        }

        String query = rawPayload.startsWith("?") ? rawPayload.substring(1) : rawPayload;
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int idx = pair.indexOf('=');
            String rawKey = idx >= 0 ? pair.substring(0, idx) : pair;
            String rawVal = idx >= 0 ? pair.substring(idx + 1) : "";
            String key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8);
            String value = URLDecoder.decode(rawVal, StandardCharsets.UTF_8);
            if (hasText(key)) {
                params.put(key, value);
            }
        }
        return params;
    }

    private static BigDecimal parseVnpayAmount(String rawAmount) {
        BigDecimal minorUnits = new BigDecimal(rawAmount);
        BigDecimal vnd = minorUnits.divide(VNPAY_AMOUNT_MULTIPLIER);
        BigDecimal stripped = vnd.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static Instant parseVnpayTimestamp(String vnpPayDate) {
        if (!hasText(vnpPayDate)) {
            return null;
        }
        try {
            LocalDateTime ldt = LocalDateTime.parse(vnpPayDate.trim(), VNPAY_TIME_FORMAT);
            return ldt.atZone(VIETNAM_ZONE).toInstant();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String sanitizeOrderInfo(String description, Long orderCode) {
        String source = hasText(description) ? description.trim() : "Thanh toan don hang " + orderCode;
        String normalized = Normalizer.normalize(source, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .replaceAll("[^a-zA-Z0-9\\s.,_:-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (normalized.isEmpty()) {
            return "Thanh toan don hang " + orderCode;
        }
        return normalized.length() > 255 ? normalized.substring(0, 255) : normalized;
    }

    private String resolveReturnUrl(String commandReturnUrl) {
        if (hasText(commandReturnUrl)) {
            return commandReturnUrl.trim();
        }
        return hasText(properties.getReturnUrl()) ? properties.getReturnUrl().trim() : "";
    }

    private static String generateRequestId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    private static String resolveOrDefault(String value, String fallback) {
        return hasText(value) ? value.trim() : fallback;
    }

    private void requireCredentials() {
        if (!hasText(properties.getTmnCode()) || !hasText(properties.getHashSecret())) {
            throw new PaymentGatewayException("VNPay credentials (VNPAY_TMN_CODE, VNPAY_HASH_SECRET) are not configured");
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
