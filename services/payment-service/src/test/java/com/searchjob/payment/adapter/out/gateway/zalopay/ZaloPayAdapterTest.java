package com.searchjob.payment.adapter.out.gateway.zalopay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.config.ZaloPayProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.model.PaymentLinkCommand;
import com.searchjob.payment.domain.model.RefundCommand;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ZaloPayAdapterTest {

    @Test
    void parses_signed_successful_callback() throws Exception {
        ZaloPayProperties properties = new ZaloPayProperties();
        properties.setAppId("2553");
        properties.setKey1("key1");
        properties.setKey2("key2");
        ZaloPayAdapter adapter = new ZaloPayAdapter(properties, new ObjectMapper());
        String data = "{\"app_id\":2553,\"app_trans_id\":\"261101_123456\","
                + "\"zp_trans_id\":987654,\"amount\":499000}";
        String callback = new ObjectMapper().writeValueAsString(Map.of(
                "data", data,
                "mac", PaymentSignatureUtils.hmacSha256(data, "key2"),
                "type", 1
        ));

        var notification = adapter.parseAndVerifyWebhook(callback);

        assertThat(notification.orderCode()).isEqualTo(123456L);
        assertThat(notification.amount()).hasToString("499000");
        assertThat(notification.providerTransactionId()).isEqualTo("987654");
        assertThat(notification.successful()).isTrue();
    }

    @Test
    void rejects_callback_with_invalid_mac() {
        ZaloPayProperties properties = new ZaloPayProperties();
        properties.setAppId("2553");
        properties.setKey1("key1");
        properties.setKey2("key2");
        ZaloPayAdapter adapter = new ZaloPayAdapter(properties, new ObjectMapper());

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(
                "{\"data\":\"{}\",\"mac\":\"bad\"}"))
                .isInstanceOf(InvalidSignatureException.class);
    }

    @Test
    void processes_zalopay_refund_successfully() {
        ZaloPayProperties properties = new ZaloPayProperties();
        properties.setAppId("2553");
        properties.setKey1("key1");
        properties.setKey2("key2");
        properties.setBaseUrl("https://sb-openapi.zalopay.vn");

        RestClient.Builder builder = RestClient.builder().baseUrl(properties.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://sb-openapi.zalopay.vn/v2/refund"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"Giao dịch thành công\",\"refund_id\":\"261127_2553_999\"}",
                        MediaType.APPLICATION_JSON));

        ZaloPayAdapter adapter = new ZaloPayAdapter(properties, new ObjectMapper(), builder.build());
        var result = adapter.refundPayment(new RefundCommand(
                123456L, "987654", "261127_123456", BigDecimal.valueOf(499000), "Admin refund", "ref-1"));

        assertThat(result.success()).isTrue();
        assertThat(result.providerRefundId()).isEqualTo("261127_2553_999");
        server.verify();
    }

    @Test
    void queries_payment_status_extracting_real_zp_trans_id_and_amount() {
        ZaloPayProperties properties = new ZaloPayProperties();
        properties.setAppId("2553");
        properties.setKey1("key1");
        properties.setKey2("key2");
        properties.setBaseUrl("https://sb-openapi.zalopay.vn");

        RestClient.Builder builder = RestClient.builder().baseUrl(properties.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://sb-openapi.zalopay.vn/v2/query"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"Giao dịch thành công\",\"zp_trans_id\":2611270001234,\"amount\":499000}",
                        MediaType.APPLICATION_JSON));

        ZaloPayAdapter adapter = new ZaloPayAdapter(properties, new ObjectMapper(), builder.build());
        var info = adapter.getPaymentLinkInfo(123456L, "261127_123456");

        assertThat(info.status()).isEqualTo("PAID");
        assertThat(info.providerTransactionId()).isEqualTo("2611270001234");
        assertThat(info.paidAmount()).isEqualByComparingTo(BigDecimal.valueOf(499000));
        server.verify();
    }

    @Test
    void creates_payment_link_via_zalopay_openapi_and_trims_credentials() {
        ZaloPayProperties properties = new ZaloPayProperties();
        properties.setAppId("2554");
        properties.setKey1(" sdngKKJmqEMzvh5QQcdD2A9XBSKUNaYn ");
        properties.setKey2(" trMrHtvjo6myautxDUiAcYsVtaeQ8nhf ");
        properties.setAppUser(" talentai ");
        properties.setBaseUrl("https://sb-openapi.zalopay.vn");

        RestClient.Builder builder = RestClient.builder().baseUrl(properties.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://sb-openapi.zalopay.vn/v2/create"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"Giao dịch thành công\",\"order_url\":\"https://sbgateway.zalopay.vn/pay/123\",\"qr_code\":\"000201...\"}",
                        MediaType.APPLICATION_JSON));

        ZaloPayAdapter adapter = new ZaloPayAdapter(properties, new ObjectMapper(), builder.build());
        var result = adapter.createPaymentLink(new PaymentLinkCommand(
                123456L, BigDecimal.valueOf(499000), "Basic Plan",
                "https://talentai.me/return", "https://talentai.me/cancel"));

        assertThat(result.checkoutUrl()).isEqualTo("https://sbgateway.zalopay.vn/pay/123");
        assertThat(result.qrCode()).isEqualTo("000201...");
        assertThat(result.paymentLinkId()).endsWith("_123456");
        server.verify();
    }
}
