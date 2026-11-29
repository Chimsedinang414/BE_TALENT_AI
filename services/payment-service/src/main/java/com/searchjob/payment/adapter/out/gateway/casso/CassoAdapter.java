package com.searchjob.payment.adapter.out.gateway.casso;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.config.CassoProperties;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import com.searchjob.payment.domain.model.RefundCommand;
import com.searchjob.payment.domain.model.RefundResult;
import com.searchjob.payment.adapter.out.gateway.vietqr.VietQrAdapter;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** VietQR payment-link generation with Casso Flow V2 webhook verification and reconciliation. */
@Component
public class CassoAdapter implements PaymentGatewayPort {

    private static final String PROVIDER_NAME = "CASSO";
    private static final String SIGNATURE_HEADER = "X-Casso-Signature";
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("(?<!\\d)(\\d{10,18})(?!\\d)");

    private final CassoProperties properties;
    private final VietQrAdapter vietQrAdapter;
    private final VietQrProperties vietQrProperties;
    private final ObjectMapper objectMapper;

    public CassoAdapter(CassoProperties properties,
                        VietQrAdapter vietQrAdapter,
                        VietQrProperties vietQrProperties,
                        ObjectMapper objectMapper) {
        this.properties = properties;
        this.vietQrAdapter = vietQrAdapter;
        this.vietQrProperties = vietQrProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
        return vietQrAdapter.createPaymentLink(command);
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
        return parseAndVerifyWebhook(rawPayload, "{}");
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload, String headersJson) {
        String secret = properties.getWebhookSecret();
        if (secret == null || secret.isBlank()) {
            throw new InvalidSignatureException("Casso webhook secret is not configured");
        }

        JsonNode payload = readJson(rawPayload, "Casso webhook payload");
        if (payload == null || !payload.isObject()) {
            throw new PaymentGatewayException("Casso webhook payload must be a JSON object");
        }

        CassoSignature signature = parseSignatureHeader(headersJson);
        verifySignature(payload, signature, secret);
        return parseNotification(payload, signature.timestamp());
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
        return vietQrAdapter.getPaymentLinkInfo(orderCode);
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        return vietQrAdapter.cancelPaymentLink(orderCode, cancellationReason);
    }

    @Override
    public RefundResult refundPayment(RefundCommand command) {
        return vietQrAdapter.refundPayment(command);
    }

    private JsonNode readJson(String json, String label) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new PaymentGatewayException("Malformed " + label, e);
        }
    }

    private CassoSignature parseSignatureHeader(String headersJson) {
        JsonNode headers = readJson(headersJson, "Casso webhook headers");
        String headerValue = null;
        if (headers != null && headers.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = headers.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (SIGNATURE_HEADER.equalsIgnoreCase(field.getKey())) {
                    headerValue = field.getValue().asText(null);
                    break;
                }
            }
        }
        if (headerValue == null || headerValue.isBlank()) {
            throw new InvalidSignatureException("Casso webhook is missing X-Casso-Signature");
        }

        Map<String, String> parts = new HashMap<>();
        for (String part : headerValue.split(",")) {
            String[] entry = part.trim().split("=", 2);
            if (entry.length != 2 || parts.putIfAbsent(entry[0].trim(), entry[1].trim()) != null) {
                throw new InvalidSignatureException("Casso webhook signature header is malformed");
            }
        }

        String timestampValue = parts.get("t");
        String signatureValue = parts.get("v1");
        if (timestampValue == null || signatureValue == null || !signatureValue.matches("(?i)[0-9a-f]{128}")) {
            throw new InvalidSignatureException("Casso webhook signature header is malformed");
        }
        try {
            long timestampMillis = Long.parseLong(timestampValue);
            if (timestampMillis <= 0) {
                throw new NumberFormatException("Timestamp must be positive");
            }
            return new CassoSignature(Instant.ofEpochMilli(timestampMillis), signatureValue);
        } catch (NumberFormatException e) {
            throw new InvalidSignatureException("Casso webhook signature timestamp is invalid");
        }
    }

    private void verifySignature(JsonNode payload, CassoSignature signature, String secret) {
        try {
            String canonicalPayload = objectMapper.writeValueAsString(sortObjectKeys(payload));
            String signedMessage = signature.timestamp().toEpochMilli() + "." + canonicalPayload;
            String expectedSignature = PaymentSignatureUtils.hmacSha512(signedMessage, secret);
            if (!PaymentSignatureUtils.matches(expectedSignature, signature.value())) {
                throw new InvalidSignatureException("Casso webhook signature is invalid");
            }
        } catch (JsonProcessingException e) {
            throw new PaymentGatewayException("Unable to canonicalize Casso webhook payload", e);
        }
    }

    private JsonNode sortObjectKeys(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = objectMapper.createObjectNode();
            List<String> keys = new ArrayList<>();
            node.fieldNames().forEachRemaining(keys::add);
            keys.sort(Comparator.naturalOrder());
            for (String key : keys) {
                sorted.set(key, sortObjectKeys(node.get(key)));
            }
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode sorted = objectMapper.createArrayNode();
            for (JsonNode child : node) {
                sorted.add(sortObjectKeys(child));
            }
            return sorted;
        }
        return node;
    }

    private PaymentWebhookNotification parseNotification(JsonNode payload, Instant eventTimestamp) {
        if (!"0".equals(payload.path("error").asText())) {
            throw new PaymentGatewayException("Casso reported an error for the bank transaction");
        }

        JsonNode transaction = payload.path("data");
        if (!transaction.isObject()) {
            throw new PaymentGatewayException("Casso Webhook V2 data must contain one transaction object");
        }

        String configuredAccount = normalizeAccountNumber(vietQrProperties.getAccountNo());
        String receivedAccount = normalizeAccountNumber(transaction.path("accountNumber").asText(null));
        if (configuredAccount.isBlank() || receivedAccount.isBlank() || !configuredAccount.equals(receivedAccount)) {
            throw new PaymentGatewayException("Casso webhook transaction account does not match the VietQR destination account");
        }

        String transactionId = transaction.path("id").asText(null);
        if (transactionId == null || transactionId.isBlank()) {
            throw new PaymentGatewayException("Casso webhook transaction is missing its unique id");
        }

        String description = transaction.path("description").asText(null);
        Long orderCode = extractOrderCode(description);
        if (orderCode == null) {
            throw new PaymentGatewayException("Casso webhook transaction description is missing a valid order code");
        }

        BigDecimal amount;
        try {
            amount = new BigDecimal(transaction.path("amount").asText());
        } catch (NumberFormatException e) {
            throw new PaymentGatewayException("Casso webhook transaction amount is invalid", e);
        }
        if (amount.signum() <= 0) {
            throw new PaymentGatewayException("Casso webhook only accepts positive incoming transactions");
        }

        return new PaymentWebhookNotification(
                orderCode,
                amount,
                "CASSO-" + transactionId,
                null,
                true,
                eventTimestamp
        );
    }

    private Long extractOrderCode(String description) {
        if (description == null) {
            return null;
        }
        Matcher matcher = ORDER_CODE_PATTERN.matcher(description);
        if (!matcher.find()) {
            return null;
        }
        String code = matcher.group(1);
        if (matcher.find()) {
            throw new PaymentGatewayException("Casso webhook transaction description contains ambiguous order codes");
        }
        try {
            return Long.parseLong(code);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String normalizeAccountNumber(String accountNumber) {
        return accountNumber == null ? "" : accountNumber.replaceAll("\\D", "");
    }

    private record CassoSignature(Instant timestamp, String value) {
    }
}
