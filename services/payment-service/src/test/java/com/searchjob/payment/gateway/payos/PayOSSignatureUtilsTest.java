package com.searchjob.payment.gateway.payos;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayOSSignatureUtilsTest {

    private static final String CHECKSUM_KEY = "test-checksum-key-1234567890abcdef";

    @Test
    @DisplayName("should calculate HMAC SHA256 correctly")
    void should_calculate_hmac_sha256_correctly() {
        String data = "amount=10000&cancelUrl=http://cancel&description=test&orderCode=123&returnUrl=http://return";
        String signature = PayOSSignatureUtils.calculateHmacSha256(data, CHECKSUM_KEY);

        assertThat(signature).isNotNull().isNotBlank().hasSize(64);
    }

    @Test
    @DisplayName("should throw IllegalArgumentException when data or key is null")
    void should_throw_exception_when_data_or_key_null() {
        assertThatThrownBy(() -> PayOSSignatureUtils.calculateHmacSha256(null, CHECKSUM_KEY))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PayOSSignatureUtils.calculateHmacSha256("data", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should format payment request data string in alphabetical order")
    void should_format_payment_request_data_string_in_alphabetical_order() {
        String dataString = PayOSSignatureUtils.createPaymentRequestDataString(
                50000L, "http://cancel", "Test Order", 99999L, "http://return"
        );

        assertThat(dataString).isEqualTo(
                "amount=50000&cancelUrl=http://cancel&description=Test Order&orderCode=99999&returnUrl=http://return"
        );
    }

    @Test
    @DisplayName("should format webhook data string in alphabetical order sorted by key")
    void should_format_webhook_data_string_in_alphabetical_order() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderCode", 12345L);
        map.put("amount", 2000L);
        map.put("description", "Payment");
        map.put("reference", "REF123");

        String result = PayOSSignatureUtils.createWebhookDataString(map);

        assertThat(result).isEqualTo("amount=2000&description=Payment&orderCode=12345&reference=REF123");
    }

    @Test
    @DisplayName("should verify webhook signature successfully when signature matches")
    void should_verify_webhook_signature_successfully_when_signature_matches() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderCode", 12345L);
        map.put("amount", 2000L);
        map.put("description", "Payment");

        String dataString = PayOSSignatureUtils.createWebhookDataString(map);
        String expectedSignature = PayOSSignatureUtils.calculateHmacSha256(dataString, CHECKSUM_KEY);

        boolean isValid = PayOSSignatureUtils.verifyWebhookSignature(map, expectedSignature, CHECKSUM_KEY);

        assertThat(isValid).isTrue();
    }

    @Test
    @DisplayName("should fail webhook signature verification when payload or signature is tampered")
    void should_fail_webhook_signature_verification_when_tampered() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderCode", 12345L);
        map.put("amount", 2000L);

        boolean isValid = PayOSSignatureUtils.verifyWebhookSignature(map, "fake-signature", CHECKSUM_KEY);

        assertThat(isValid).isFalse();
    }
}

