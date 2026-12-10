package com.searchjob.payment.adapter.out.gateway.vnpay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.config.DemoCheckoutProperties;
import com.searchjob.payment.config.VnpayProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.RefundCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class VnpayAdapterTest {

    private VnpayProperties properties;
    private ObjectMapper objectMapper;
    private Clock fixedClock;

    @BeforeEach
    void setUp() {
        properties = new VnpayProperties();
        properties.setTmnCode("TALENT01");
        properties.setHashSecret("VNPAY_TEST_SECRET_KEY_2026_SECURE");
        properties.setPayUrl("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
        properties.setApiUrl("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction");
        properties.setReturnUrl("https://talentai.vn/recruiter/billing/vnpay-return");
        properties.setOrderExpiryMinutes(15);

        objectMapper = new ObjectMapper();
        fixedClock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    @DisplayName("should create signed VNPay v2.1.0 checkout URL with amount multiplied by 100")
    void should_create_signed_vnpay_checkout_url() {
        VnpayAdapter adapter = new VnpayAdapter(
                properties, objectMapper, RestClient.builder().build(), null, null, fixedClock);

        var result = adapter.createPaymentLink(new PaymentLinkCommand(
                1729482103948L,
                new BigDecimal("499000"),
                "Thanh toán gói Basic TalentAI",
                "https://talentai.vn/recruiter/billing/success",
                "https://talentai.vn/recruiter/billing/cancel"
        ));

        assertThat(result.orderCode()).isEqualTo(1729482103948L);
        assertThat(result.paymentLinkId()).isEqualTo("1729482103948");
        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.checkoutUrl())
                .startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?")
                .contains("vnp_Version=2.1.0")
                .contains("vnp_Command=pay")
                .contains("vnp_TmnCode=TALENT01")
                .contains("vnp_Amount=49900000")
                .contains("vnp_CurrCode=VND")
                .contains("vnp_TxnRef=1729482103948")
                .contains("vnp_OrderInfo=Thanh+toan+goi+Basic+TalentAI")
                .contains("vnp_CreateDate=20261210170000")
                .contains("vnp_ExpireDate=20261210171500")
                .contains("vnp_SecureHash=");

        // Verify the signature in the generated URL is self-consistent
        URI uri = URI.create(result.checkoutUrl());
        String rawQuery = uri.getRawQuery();
        int hashIdx = rawQuery.lastIndexOf("&vnp_SecureHash=");
        String hashData = rawQuery.substring(0, hashIdx);
        String actualHash = rawQuery.substring(hashIdx + "&vnp_SecureHash=".length());
        String expectedHash = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret());
        assertThat(actualHash).isEqualTo(expectedHash);
    }

    @Test
    @DisplayName("should parse and verify valid signed VNPay IPN query string")
    void should_parse_and_verify_signed_vnpay_ipn_query() {
        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper);

        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Amount", "49900000");
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_OrderInfo", "Thanh toan goi Basic");
        params.put("vnp_PayDate", "20261210170530");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TmnCode", "TALENT01");
        params.put("vnp_TransactionNo", "14689012");
        params.put("vnp_TransactionStatus", "00");
        params.put("vnp_TxnRef", "1729482103948");

        String hashData = VnpayAdapter.buildSignedQueryString(params);
        String signature = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret());
        String rawQuery = hashData + "&vnp_SecureHashType=HMACSHA512&vnp_SecureHash=" + signature;

        var notification = adapter.parseAndVerifyWebhook(rawQuery);

        assertThat(notification.orderCode()).isEqualTo(1729482103948L);
        assertThat(notification.amount()).isEqualByComparingTo("499000");
        assertThat(notification.providerTransactionId()).isEqualTo("14689012");
        assertThat(notification.providerOrderId()).isEqualTo("1729482103948");
        assertThat(notification.successful()).isTrue();
        assertThat(notification.eventTimestamp()).isEqualTo(Instant.parse("2026-12-10T10:05:30Z"));
    }

    @Test
    @DisplayName("should mark notification unsuccessful when vnp_ResponseCode is not 00")
    void should_mark_unsuccessful_when_response_code_is_not_00() {
        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper);

        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Amount", "49900000");
        params.put("vnp_ResponseCode", "24");
        params.put("vnp_TmnCode", "TALENT01");
        params.put("vnp_TransactionNo", "0");
        params.put("vnp_TransactionStatus", "02");
        params.put("vnp_TxnRef", "1729482103948");

        String hashData = VnpayAdapter.buildSignedQueryString(params);
        String signature = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret());

        var notification = adapter.parseAndVerifyWebhook(hashData + "&vnp_SecureHash=" + signature);

        assertThat(notification.successful()).isFalse();
        assertThat(notification.orderCode()).isEqualTo(1729482103948L);
    }

    @Test
    @DisplayName("should reject VNPay callback when signature is invalid or tampered")
    void should_reject_vnpay_callback_with_invalid_signature() {
        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper);

        String tamperedQuery = "vnp_Amount=49900000&vnp_ResponseCode=00&vnp_TmnCode=TALENT01"
                + "&vnp_TxnRef=1729482103948&vnp_SecureHash=invalidhashvalue";

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(tamperedQuery))
                .isInstanceOf(InvalidSignatureException.class);
    }

    @Test
    @DisplayName("should reject VNPay callback when vnp_TmnCode does not match configuration")
    void should_reject_vnpay_callback_with_wrong_tmn_code() {
        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper);

        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Amount", "49900000");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TmnCode", "OTHER_MERCHANT");
        params.put("vnp_TxnRef", "1729482103948");

        String hashData = VnpayAdapter.buildSignedQueryString(params);
        String signature = PaymentSignatureUtils.hmacSha512(hashData, properties.getHashSecret());

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(hashData + "&vnp_SecureHash=" + signature))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("vnp_TmnCode");
    }

    @Test
    @DisplayName("should query payment status via VNPay querydr API")
    void should_query_payment_status_via_vnpay_querydr() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(properties.getApiUrl()))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"vnp_ResponseCode\":\"00\",\"vnp_TransactionStatus\":\"00\",\"vnp_TransactionNo\":\"14689012\",\"vnp_Amount\":\"49900000\"}",
                        MediaType.APPLICATION_JSON));

        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper, builder.build());
        var info = adapter.getPaymentLinkInfo(1729482103948L);

        assertThat(info.status()).isEqualTo("PAID");
        assertThat(info.providerTransactionId()).isEqualTo("14689012");
        assertThat(info.paidAmount()).isEqualByComparingTo("499000");
        server.verify();
    }

    @Test
    @DisplayName("should refund payment via VNPay refund API")
    void should_refund_payment_via_vnpay_api() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(properties.getApiUrl()))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"vnp_ResponseCode\":\"00\",\"vnp_Message\":\"Success\",\"vnp_TransactionNo\":\"99887766\"}",
                        MediaType.APPLICATION_JSON));

        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper, builder.build());
        var result = adapter.refundPayment(new RefundCommand(
                1729482103948L, "14689012", "1729482103948",
                BigDecimal.valueOf(499000), "Admin refund", "ref-001"));

        assertThat(result.success()).isTrue();
        assertThat(result.manualActionRequired()).isFalse();
        assertThat(result.providerRefundId()).isEqualTo("99887766");
        server.verify();
    }

    @Test
    @DisplayName("should generate demo checkout URL and QR when demo mode is enabled")
    void should_generate_demo_checkout_when_demo_mode_enabled() {
        DemoCheckoutProperties demoProps = new DemoCheckoutProperties();
        demoProps.setEnabled(true);
        demoProps.setPublicBaseUrl("https://api.talentai.me");
        demoProps.setQrImageBaseUrl("https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=");
        demoProps.setSigningSecret("demo-secret-key-2026");

        DemoCheckoutTokenHelper helper = new DemoCheckoutTokenHelper(demoProps, properties, "");
        VnpayAdapter adapter = new VnpayAdapter(properties, objectMapper, helper);

        var result = adapter.createPaymentLink(new PaymentLinkCommand(
                9224113034581L,
                new BigDecimal("499000.00"),
                "Thanh toan goi Basic",
                "https://talentai.me/recruiter/billing/success",
                "https://talentai.me/recruiter/billing/cancel"
        ));

        assertThat(result.checkoutUrl())
                .startsWith("https://api.talentai.me/api/v1/webhooks/demo-checkout?")
                .contains("orderCode=9224113034581")
                .contains("sig=");
        assertThat(result.paymentLinkId()).isEqualTo("vnpay-demo-9224113034581");
        assertThat(adapter.cancelPaymentLink(9224113034581L, "Cancelled")).isTrue();
    }
}
