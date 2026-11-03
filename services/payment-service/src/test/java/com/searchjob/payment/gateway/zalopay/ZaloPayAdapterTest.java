package com.searchjob.payment.gateway.zalopay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.config.ZaloPayProperties;
import com.searchjob.payment.exception.InvalidSignatureException;
import com.searchjob.payment.gateway.PaymentSignatureUtils;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        String callback = new ObjectMapper().writeValueAsString(java.util.Map.of(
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
}
