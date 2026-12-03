package com.searchjob.payment.adapter.out.gateway;

import com.searchjob.payment.config.DemoCheckoutProperties;
import com.searchjob.payment.config.VietQrProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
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
        return buildCheckoutUrl(orderCode, amount, null, null);
    }

    public String buildCheckoutUrl(Long orderCode, BigDecimal amount, String returnUrl, String cancelUrl) {
        return buildSignedEndpointUrl("/api/v1/webhooks/demo-checkout", orderCode, amount, returnUrl, cancelUrl);
    }

    public String buildScanUrl(Long orderCode, BigDecimal amount, String returnUrl, String cancelUrl) {
        return buildSignedEndpointUrl("/api/v1/webhooks/demo-checkout/scan", orderCode, amount, returnUrl, cancelUrl);
    }

    private String buildSignedEndpointUrl(
            String path,
            Long orderCode,
            BigDecimal amount,
            String returnUrl,
            String cancelUrl) {
        String baseUrl = demoProperties.getPublicBaseUrl();
        String normalizedBase = (baseUrl == null || baseUrl.isBlank())
                ? DEFAULT_PUBLIC_BASE_URL
                : baseUrl.trim().replaceAll("/+$", "");
        String normalizedAmount = normalizeAmount(amount);
        String safeReturnUrl = sanitizeRedirectUrl(returnUrl);
        String safeCancelUrl = sanitizeRedirectUrl(cancelUrl);
        String signature = sign(orderCode, amount, safeReturnUrl, safeCancelUrl);

        StringBuilder url = new StringBuilder(normalizedBase)
                .append(path)
                .append("?orderCode=").append(orderCode)
                .append("&amount=").append(normalizedAmount);
        if (!safeReturnUrl.isEmpty()) {
            url.append("&returnUrl=").append(URLEncoder.encode(safeReturnUrl, StandardCharsets.UTF_8));
        }
        if (!safeCancelUrl.isEmpty()) {
            url.append("&cancelUrl=").append(URLEncoder.encode(safeCancelUrl, StandardCharsets.UTF_8));
        }
        url.append("&sig=").append(signature);
        return url.toString();
    }

    public String buildQrImageUrl(String checkoutUrl) {
        String qrBase = demoProperties.getQrImageBaseUrl();
        String effectiveQrBase = (qrBase == null || qrBase.isBlank()) ? DEFAULT_QR_IMAGE_BASE_URL : qrBase.trim();
        return effectiveQrBase + URLEncoder.encode(checkoutUrl, StandardCharsets.UTF_8);
    }

    public String sign(Long orderCode, BigDecimal amount) {
        return sign(orderCode, amount, null, null);
    }

    public String sign(Long orderCode, BigDecimal amount, String returnUrl, String cancelUrl) {
        if (orderCode == null || amount == null) {
            throw new IllegalArgumentException("orderCode and amount are required for demo checkout signature");
        }
        String safeReturnUrl = sanitizeRedirectUrl(returnUrl);
        String safeCancelUrl = sanitizeRedirectUrl(cancelUrl);
        StringBuilder data = new StringBuilder("orderCode=")
                .append(orderCode)
                .append("&amount=")
                .append(normalizeAmount(amount));
        if (!safeReturnUrl.isEmpty() || !safeCancelUrl.isEmpty()) {
            data.append("&returnUrl=").append(safeReturnUrl)
                    .append("&cancelUrl=").append(safeCancelUrl);
        }
        return PaymentSignatureUtils.hmacSha256(data.toString(), resolveSigningSecret());
    }

    public boolean verify(Long orderCode, BigDecimal amount, String signature) {
        return verify(orderCode, amount, null, null, signature);
    }

    public boolean verify(Long orderCode, BigDecimal amount, String returnUrl, String cancelUrl, String signature) {
        if (orderCode == null || amount == null || signature == null || signature.isBlank()) {
            return false;
        }
        if (hasInvalidRedirectValue(returnUrl) || hasInvalidRedirectValue(cancelUrl)) {
            return false;
        }
        String expected = sign(orderCode, amount, returnUrl, cancelUrl);
        return PaymentSignatureUtils.matches(expected, signature.trim());
    }

    public String buildCallbackRedirectUrl(String baseRedirectUrl, Long orderCode, String provider, String status) {
        String safeBase = sanitizeRedirectUrl(baseRedirectUrl);
        if (safeBase.isEmpty()) {
            return "";
        }
        String separator = safeBase.contains("?") ? "&" : "?";
        return safeBase + separator
                + "orderCode=" + orderCode
                + "&provider=" + URLEncoder.encode(provider != null ? provider : "", StandardCharsets.UTF_8)
                + "&status=" + URLEncoder.encode(status != null ? status : "", StandardCharsets.UTF_8);
    }

    public static String sanitizeRedirectUrl(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return "";
        }
        String trimmed = candidate.trim();
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                return "";
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                return "";
            }
            return trimmed;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static boolean hasInvalidRedirectValue(String raw) {
        return raw != null && !raw.isBlank() && sanitizeRedirectUrl(raw).isEmpty();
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
