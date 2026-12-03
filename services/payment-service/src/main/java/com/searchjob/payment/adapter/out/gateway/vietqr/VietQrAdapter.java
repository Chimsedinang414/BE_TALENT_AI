package com.searchjob.payment.adapter.out.gateway.vietqr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.config.VietQrProperties;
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
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Outbound gateway adapter generating VietQR Quick Link QR URLs and verifying bank webhook payloads. */
@Component
public class VietQrAdapter implements PaymentGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(VietQrAdapter.class);
    private static final String PROVIDER_NAME = "VIETQR";
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("(\\d{10,18})");

    private final VietQrProperties properties;
    private final ObjectMapper objectMapper;
    private final DemoCheckoutTokenHelper demoCheckoutTokenHelper;

    public VietQrAdapter(VietQrProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, null);
    }

    @Autowired
    public VietQrAdapter(
            VietQrProperties properties,
            ObjectMapper objectMapper,
            @Autowired(required = false) DemoCheckoutTokenHelper demoCheckoutTokenHelper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.demoCheckoutTokenHelper = demoCheckoutTokenHelper;
    }

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public PaymentLinkResult createPaymentLink(PaymentLinkCommand command) {
        try {
            if (demoCheckoutTokenHelper != null && demoCheckoutTokenHelper.isEnabled()) {
                String demoCheckoutUrl = demoCheckoutTokenHelper.buildCheckoutUrl(
                        command.orderCode(), command.amount(), command.returnUrl(), command.cancelUrl());
                String demoScanUrl = demoCheckoutTokenHelper.buildScanUrl(
                        command.orderCode(), command.amount(), command.returnUrl(), command.cancelUrl());
                String demoQrImageUrl = demoCheckoutTokenHelper.buildQrImageUrl(demoScanUrl);

                log.info("Generated demo QR checkout link for orderCode: {}, checkoutUrl: {}",
                        command.orderCode(), demoCheckoutUrl);

                return new PaymentLinkResult(
                        command.orderCode(),
                        demoCheckoutUrl,
                        demoQrImageUrl,
                        "vietqr-" + command.orderCode(),
                        "PENDING"
                );
            }

            long amount = command.amount().longValueExact();
            String quickLink = buildQuickLinkUrl(command.orderCode(), amount);

            log.info("Generated VietQR payment link for orderCode: {}, quickLink: {}",
                    command.orderCode(), quickLink);

            return new PaymentLinkResult(
                    command.orderCode(),
                    quickLink,
                    quickLink,
                    "vietqr-" + command.orderCode(),
                    "PENDING"
            );
        } catch (Exception e) {
            log.error("Failed to generate VietQR payment link for orderCode: {}", command.orderCode(), e);
            throw new PaymentGatewayException("Failed to generate VietQR payment link: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentWebhookNotification parseAndVerifyWebhook(String rawPayload) {
        try {
            JsonNode root = objectMapper.readTree(rawPayload);

            String webhookSecret = properties.getWebhookSecret();
            if (webhookSecret == null || webhookSecret.isBlank()) {
                throw new InvalidSignatureException("VietQR webhook secret is not configured");
            }

            String signature = root.path("signature").asText(null);
            if (signature == null || signature.isBlank()) {
                signature = root.path("secureHash").asText(null);
            }
            if (signature != null && !signature.isBlank()) {
                String dataToSign = buildDataToSign(root);
                String calculatedSignature = PaymentSignatureUtils.hmacSha256(dataToSign, webhookSecret);
                if (!PaymentSignatureUtils.matches(calculatedSignature, signature)) {
                    throw new InvalidSignatureException("VietQR webhook signature is invalid");
                }
            } else {
                String token = root.path("secret").asText(null);
                if (token == null) {
                    token = root.path("token").asText(null);
                }
                if (token == null || token.isBlank() || !webhookSecret.equals(token)) {
                    throw new InvalidSignatureException("VietQR webhook is missing valid signature or verification token");
                }
            }

            Long orderCode = extractOrderCode(root);
            if (orderCode == null) {
                throw new PaymentGatewayException("VietQR webhook is missing orderCode");
            }

            BigDecimal amount = extractAmount(root);
            String providerTxnId = extractProviderTxnId(root, orderCode);
            boolean successful = isSuccessful(root);

            return new PaymentWebhookNotification(
                    orderCode,
                    amount,
                    providerTxnId,
                    "vietqr-" + orderCode,
                    successful
            );
        } catch (InvalidSignatureException | PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to parse VietQR webhook payload", e);
            throw new PaymentGatewayException("Malformed VietQR webhook payload: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentLinkResult getPaymentLinkInfo(Long orderCode) {
        String quickLink = buildQuickLinkUrl(orderCode, 0L);
        return new PaymentLinkResult(
                orderCode,
                quickLink,
                quickLink,
                "vietqr-" + orderCode,
                "PENDING"
        );
    }

    @Override
    public boolean cancelPaymentLink(Long orderCode, String cancellationReason) {
        log.info("Cancelled VietQR payment link for orderCode: {}, reason: {}", orderCode, cancellationReason);
        return true;
    }

    @Override
    public RefundResult refundPayment(RefundCommand command) {
        log.info("VietQR orderCode={} requires manual bank transfer refund. Reason: {}",
                command.orderCode(), command.reason());
        return RefundResult.manualRequired(
                "MANUAL-VIETQR-" + command.orderCode(),
                "VietQR không hỗ trợ hoàn tiền tự động qua API; cần kế toán chuyển khoản hoàn thủ công và xác nhận."
        );
    }

    private String buildQuickLinkUrl(Long orderCode, long amount) {
        String template = properties.getTemplate() != null && !properties.getTemplate().isBlank()
                ? properties.getTemplate()
                : "compact2";
        String accountName = properties.getAccountName() != null ? properties.getAccountName() : "TALENTAI";
        String encodedAccountName = URLEncoder.encode(accountName, StandardCharsets.UTF_8);
        String addInfo = String.valueOf(orderCode);

        return String.format("%s/image/%s-%s-%s.png?amount=%d&addInfo=%s&accountName=%s",
                properties.getBaseUrl(),
                properties.getBankId(),
                properties.getAccountNo(),
                template,
                amount,
                addInfo,
                encodedAccountName
        );
    }

    private Long extractOrderCode(JsonNode root) {
        if (root.has("orderCode") && !root.path("orderCode").isNull()) {
            return root.path("orderCode").asLong();
        }
        if (root.has("data") && root.path("data").has("orderCode")) {
            return root.path("data").path("orderCode").asLong();
        }
        String[] textFields = {"addInfo", "content", "description", "transferContent", "memo"};
        for (String field : textFields) {
            String text = root.path(field).asText(null);
            if (text == null && root.has("data")) {
                text = root.path("data").path(field).asText(null);
            }
            if (text != null) {
                Matcher matcher = ORDER_CODE_PATTERN.matcher(text);
                if (matcher.find()) {
                    try {
                        return Long.parseLong(matcher.group(1));
                    } catch (NumberFormatException ignored) {
                        // Continue checking other memo fields.
                    }
                }
            }
        }
        return null;
    }

    private BigDecimal extractAmount(JsonNode root) {
        if (root.has("amount") && !root.path("amount").isNull()) {
            return new BigDecimal(root.path("amount").asText());
        }
        if (root.has("data") && root.path("data").has("amount")) {
            return new BigDecimal(root.path("data").path("amount").asText());
        }
        if (root.has("transferAmount") && !root.path("transferAmount").isNull()) {
            return new BigDecimal(root.path("transferAmount").asText());
        }
        return null;
    }

    private String extractProviderTxnId(JsonNode root, Long orderCode) {
        String[] txnFields = {"providerTxnId", "transactionId", "reference", "refNo", "tranId"};
        for (String field : txnFields) {
            String txn = root.path(field).asText(null);
            if (txn == null && root.has("data")) {
                txn = root.path("data").path(field).asText(null);
            }
            if (txn != null && !txn.isBlank()) {
                return txn;
            }
        }
        return "VIETQR-" + orderCode + "-" + System.currentTimeMillis();
    }

    private boolean isSuccessful(JsonNode root) {
        if (root.has("code")) {
            String code = root.path("code").asText("");
            if ("00".equals(code) || "0".equals(code) || "200".equals(code)) {
                return true;
            }
        }
        if (root.has("status")) {
            String status = root.path("status").asText("");
            if ("PAID".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)
                    || "COMPLETED".equalsIgnoreCase(status)) {
                return true;
            }
            if ("FAILED".equalsIgnoreCase(status) || "ERROR".equalsIgnoreCase(status)
                    || "CANCELLED".equalsIgnoreCase(status)) {
                return false;
            }
        }
        if (root.has("success")) {
            return root.path("success").asBoolean(true);
        }
        return true;
    }

    private String buildDataToSign(JsonNode root) {
        Long orderCode = root.path("orderCode").asLong(0L);
        long amount = root.path("amount").asLong(0L);
        String ref = root.path("reference").asText("");
        return "amount=" + amount + "&orderCode=" + orderCode + "&reference=" + ref;
    }
}
