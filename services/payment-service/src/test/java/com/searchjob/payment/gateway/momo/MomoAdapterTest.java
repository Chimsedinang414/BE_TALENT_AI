package com.searchjob.payment.gateway.momo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.config.MomoProperties;
import com.searchjob.payment.exception.InvalidSignatureException;
import com.searchjob.payment.gateway.PaymentSignatureUtils;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MomoAdapterTest {

    @Test
    void parses_signed_successful_ipn() throws Exception {
        MomoProperties properties = new MomoProperties();
        properties.setPartnerCode("partner");
        properties.setAccessKey("access");
        properties.setSecretKey("secret");
        MomoAdapter adapter = new MomoAdapter(properties, new ObjectMapper());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("partnerCode", "partner");
        payload.put("orderId", "123456");
        payload.put("requestId", "123456");
        payload.put("amount", 499000);
        payload.put("orderInfo", "Subscription");
        payload.put("orderType", "momo_wallet");
        payload.put("transId", 987654);
        payload.put("resultCode", 0);
        payload.put("message", "Successful.");
        payload.put("payType", "qr");
        payload.put("responseTime", 1793500000000L);
        payload.put("extraData", "");
        payload.put("signature", PaymentSignatureUtils.hmacSha256(
                "accessKey=access&amount=499000&extraData=&message=Successful."
                        + "&orderId=123456&orderInfo=Subscription&orderType=momo_wallet"
                        + "&partnerCode=partner&payType=qr&requestId=123456"
                        + "&responseTime=1793500000000&resultCode=0&transId=987654",
                "secret"));

        var notification = adapter.parseAndVerifyWebhook(new ObjectMapper().writeValueAsString(payload));

        assertThat(notification.orderCode()).isEqualTo(123456L);
        assertThat(notification.amount()).hasToString("499000");
        assertThat(notification.providerTransactionId()).isEqualTo("987654");
        assertThat(notification.successful()).isTrue();
    }

    @Test
    void rejects_ipn_with_invalid_signature() {
        MomoProperties properties = new MomoProperties();
        properties.setPartnerCode("partner");
        properties.setAccessKey("access");
        properties.setSecretKey("secret");
        MomoAdapter adapter = new MomoAdapter(properties, new ObjectMapper());

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(
                "{\"orderId\":\"123456\",\"signature\":\"bad\"}"))
                .isInstanceOf(InvalidSignatureException.class);
    }
}
