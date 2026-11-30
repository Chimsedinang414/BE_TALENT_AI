package com.searchjob.payment.adapter.out.gateway;

import com.searchjob.payment.config.DemoCheckoutProperties;
import com.searchjob.payment.config.VietQrProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Signs, verifies, and builds URLs for the demo QR checkout simulator. */
@Component
public class DemoCheckoutTokenHelper {

    private static final String DEFAULT_PUBLIC_BASE_URL = "http://localhost:8000";
    private static final String DEFAULT_QR_IMAGE_BASE_URL =
            "https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=";

    private final DemoCheckoutProperties demoProperties;
    private final VietQrProperties vietQrProperties;
    private final String jwtSecret;

    public DemoCheckoutTokenHelper(
            DemoCheckoutProperties demoProperties,
            VietQrProperties vietQrProperties,
            @Value("${jwt.secret:}") String jwtSecret) {
        this.demoProperties = demoProperties;
        this.vietQrProperties = vietQrProperties;
        this.jwtSecret = jwtSecret;
    }

    public boolean isEnabled() {
        return demoProperties != null && demoProperties.isEnabled();
    }

    public String buildCheckoutUrl(Long orderCode, BigDecimal amount) {
        String baseUrl = demoProperties.getPublicBaseUrl();
        String normalizedBase = (baseUrl == null || baseUrl.isBlank())
                ? DEFAULT_PUBLIC_BASE_URL
                : baseUrl.trim().replaceAll("/+$", "");
        String normalizedAmount = normalizeAmount(amount);
        String signature = sign(orderCode, amount);
        return normalizedBase + "/api/v1/webhooks/demo-checkout?orderCode=" + orderCode
                + "&amount=" + normalizedAmount
                + "&sig=" + signature;
    }

    public String buildQrImageUrl(String checkoutUrl) {
        String qrBase = demoProperties.getQrImageBaseUrl();
        String effectiveQrBase = (qrBase == null || qrBase.isBlank()) ? DEFAULT_QR_IMAGE_BASE_URL : qrBase.trim();
        return effectiveQrBase + URLEncoder.encode(checkoutUrl, StandardCharsets.UTF_8);
    }

    public String sign(Long orderCode, BigDecimal amount) {
        if (orderCode == null || amount == null) {
            throw new IllegalArgumentException("orderCode and amount are required for demo checkout signature");
        }
        String data = "orderCode=" + orderCode + "&amount=" + normalizeAmount(amount);
        return PaymentSignatureUtils.hmacSha256(data, resolveSigningSecret());
    }

    public boolean verify(Long orderCode, BigDecimal amount, String signature) {
        if (orderCode == null || amount == null || signature == null || signature.isBlank()) {
            return false;
        }
        String expected = sign(orderCode, amount);
        return PaymentSignatureUtils.matches(expected, signature.trim());
    }

    public static String normalizeAmount(BigDecimal amount) {
        BigDecimal stripped = amount.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0).toPlainString() : stripped.toPlainString();
    }

    private String resolveSigningSecret() {
        if (demoProperties != null && hasText(demoProperties.getSigningSecret())) {
            return demoProperties.getSigningSecret().trim();
        }
        if (vietQrProperties != null && hasText(vietQrProperties.getWebhookSecret())) {
            return vietQrProperties.getWebhookSecret().trim();
        }
        if (hasText(jwtSecret)) {
            return jwtSecret.trim();
        }
        throw new IllegalStateException(
                "No signing secret configured for demo checkout (set PAYMENT_DEMO_SECRET, VIETQR_WEBHOOK_SECRET, or JWT_SECRET)");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
