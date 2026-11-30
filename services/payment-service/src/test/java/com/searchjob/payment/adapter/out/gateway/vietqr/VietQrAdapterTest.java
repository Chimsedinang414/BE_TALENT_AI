package com.searchjob.payment.adapter.out.gateway.vietqr;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.config.DemoCheckoutProperties;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.PaymentLinkResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VietQrAdapterTest {

    private VietQrProperties properties;
    private VietQrAdapter adapter;

    @BeforeEach
    void setUp() {
        properties = new VietQrProperties();
        properties.setBankId("970422");
        properties.setAccountNo("0123456789");
        properties.setAccountName("TALENTAI");
        properties.setTemplate("compact2");
        properties.setWebhookSecret("test-secret-key-123");
        properties.setBaseUrl("https://img.vietqr.io");

        adapter = new VietQrAdapter(properties, new ObjectMapper().findAndRegisterModules());
    }

    @Test
    @DisplayName("should generate standard VietQR quick link correctly")
    void should_generate_quick_link() {
        PaymentLinkCommand command = new PaymentLinkCommand(
                1729482103948L, BigDecimal.valueOf(499000), "Thanh toan don hang",
                "https://talentai.vn/return", "https://talentai.vn/cancel");

        PaymentLinkResult result = adapter.createPaymentLink(command);

        assertThat(result).isNotNull();
        assertThat(result.orderCode()).isEqualTo(1729482103948L);
        assertThat(result.checkoutUrl())
                .contains("https://img.vietqr.io/image/970422-0123456789-compact2.png")
                .contains("amount=499000")
                .contains("addInfo=1729482103948")
                .contains("accountName=TALENTAI");
        assertThat(result.status()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("should return VIETQR as provider name")
    void should_return_provider_name() {
        assertThat(adapter.getProviderName()).isEqualTo("VIETQR");
    }

    @Test
    @DisplayName("should parse valid webhook notification successfully")
    void should_parse_valid_webhook() {
        long orderCode = 1729482103948L;
        long amount = 499000L;
        String reference = "FT2411150001";
        String dataToSign = "amount=" + amount + "&orderCode=" + orderCode + "&reference=" + reference;
        String signature = PaymentSignatureUtils.hmacSha256(dataToSign, properties.getWebhookSecret());

        String payload = String.format("""
                {
                    "orderCode": %d,
                    "amount": %d,
                    "reference": "%s",
                    "code": "00",
                    "signature": "%s"
                }
                """, orderCode, amount, reference, signature);

        PaymentWebhookNotification notification = adapter.parseAndVerifyWebhook(payload);

        assertThat(notification).isNotNull();
        assertThat(notification.orderCode()).isEqualTo(orderCode);
        assertThat(notification.amount()).isEqualByComparingTo(BigDecimal.valueOf(amount));
        assertThat(notification.providerTransactionId()).isEqualTo(reference);
        assertThat(notification.successful()).isTrue();
    }

    @Test
    @DisplayName("should throw InvalidSignatureException when webhook signature does not match")
    void should_throw_when_invalid_signature() {
        String payload = """
                {
                    "orderCode": 1729482103948,
                    "amount": 499000,
                    "reference": "FT2411150001",
                    "signature": "invalid-signature-hash"
                }
                """;

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(payload))
                .isInstanceOf(InvalidSignatureException.class);
    }

    @Test
    @DisplayName("should throw PaymentGatewayException when webhook is missing orderCode")
    void should_throw_when_missing_order_code() {
        String reference = "FT2411150001";
        String signature = signature(0, 499000, reference);
        String payload = """
                {
                    "amount": 499000,
                    "reference": "FT2411150001",
                    "signature": "%s"
                }
                """.formatted(signature);

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(payload))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("missing orderCode");
    }

    @Test
    @DisplayName("cancelPaymentLink returns true for VietQR")
    void should_cancel_payment_link() {
        assertThat(adapter.cancelPaymentLink(123456L, "User request")).isTrue();
    }

    @Test
    @DisplayName("getPaymentLinkInfo returns valid payment link result")
    void should_get_payment_link_info() {
        PaymentLinkResult result = adapter.getPaymentLinkInfo(1729482103948L);
        assertThat(result).isNotNull();
        assertThat(result.orderCode()).isEqualTo(1729482103948L);
        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.checkoutUrl()).contains("1729482103948");
    }

    @Test
    @DisplayName("should extract orderCode from transfer content or description when not in direct orderCode field")
    void should_extract_order_code_from_transfer_content() {
        String reference = "FT2411159999";
        String signature = signature(0, 499000, reference);
        String payload = """
                {
                    "content": "TALENTAI DH1729482103948 thanh toan",
                    "amount": 499000,
                    "reference": "FT2411159999",
                    "signature": "%s"
                }
                """.formatted(signature);

        PaymentWebhookNotification notification = adapter.parseAndVerifyWebhook(payload);
        assertThat(notification).isNotNull();
        assertThat(notification.orderCode()).isEqualTo(1729482103948L);
        assertThat(notification.amount()).isEqualByComparingTo(BigDecimal.valueOf(499000));
        assertThat(notification.successful()).isTrue();
    }

    @Test
    @DisplayName("should verify token correctly when webhook secret matches token")
    void should_verify_webhook_token() {
        String payload = """
                {
                    "orderCode": 1729482103948,
                    "amount": 499000,
                    "reference": "REF-TOKEN",
                    "token": "test-secret-key-123",
                    "code": "00"
                }
                """;

        PaymentWebhookNotification notification = adapter.parseAndVerifyWebhook(payload);
        assertThat(notification).isNotNull();
        assertThat(notification.orderCode()).isEqualTo(1729482103948L);
        assertThat(notification.successful()).isTrue();
    }

    @Test
    @DisplayName("should parse failed webhook notification when code is not 00")
    void should_detect_failed_webhook() {
        String reference = "REF-FAIL";
        String signature = signature(1729482103948L, 499000, reference);
        String payload = """
                {
                    "orderCode": 1729482103948,
                    "amount": 499000,
                    "reference": "REF-FAIL",
                    "code": "99",
                    "status": "FAILED",
                    "signature": "%s"
                }
                """.formatted(signature);

        PaymentWebhookNotification notification = adapter.parseAndVerifyWebhook(payload);
        assertThat(notification).isNotNull();
        assertThat(notification.successful()).isFalse();
    }

    @Test
    @DisplayName("should reject unsigned webhook lacking both signature and token when webhookSecret is configured")
    void should_throw_when_secret_configured_and_signature_and_token_both_missing() {
        String payload = """
                {
                    "orderCode": 1729482103948,
                    "amount": 499000,
                    "reference": "FT2411150001",
                    "code": "00"
                }
                """;

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(payload))
                .isInstanceOf(InvalidSignatureException.class)
                .hasMessageContaining("missing valid signature or verification token");
    }

    @Test
    @DisplayName("should reject webhook when verification secret is not configured")
    void should_reject_webhook_when_secret_is_not_configured() {
        properties.setWebhookSecret("");
        String payload = """
                {
                    "orderCode": 1729482103948,
                    "amount": 499000,
                    "reference": "FT2411150001"
                }
                """;

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(payload))
                .isInstanceOf(InvalidSignatureException.class)
                .hasMessageContaining("secret is not configured");
    }

    @Test
    @DisplayName("should generate signed demo checkout URL and QR image URL when demo mode is enabled")
    void should_generate_demo_checkout_and_qr_url_when_demo_mode_enabled() {
        DemoCheckoutProperties demoProps = new DemoCheckoutProperties();
        demoProps.setEnabled(true);
        demoProps.setPublicBaseUrl("https://api.talentai.me/");
        demoProps.setQrImageBaseUrl("https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=");
        demoProps.setSigningSecret("demo-secret-key-2026");

        DemoCheckoutTokenHelper helper = new DemoCheckoutTokenHelper(demoProps, properties, "");
        VietQrAdapter demoAdapter = new VietQrAdapter(
                properties, new ObjectMapper().findAndRegisterModules(), helper);

        PaymentLinkCommand command = new PaymentLinkCommand(
                1729482103948L, new BigDecimal("499000.00"), "Thanh toan don hang",
                "https://talentai.vn/return", "https://talentai.vn/cancel");

        PaymentLinkResult result = demoAdapter.createPaymentLink(command);

        assertThat(result.checkoutUrl())
                .startsWith("https://api.talentai.me/api/v1/webhooks/demo-checkout?")
                .contains("orderCode=1729482103948")
                .contains("amount=499000")
                .contains("sig=");
        assertThat(result.qrCode())
                .startsWith("https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=")
                .contains("demo-checkout");
    }

    private String signature(long orderCode, long amount, String reference) {
        String dataToSign = "amount=" + amount + "&orderCode=" + orderCode + "&reference=" + reference;
        return PaymentSignatureUtils.hmacSha256(dataToSign, properties.getWebhookSecret());
    }
}
