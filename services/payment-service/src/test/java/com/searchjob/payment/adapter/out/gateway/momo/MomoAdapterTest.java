package com.searchjob.payment.adapter.out.gateway.momo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.config.MomoProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.model.RefundCommand;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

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

    @Test
    void processes_signed_momo_refund_successfully() {
        MomoProperties properties = new MomoProperties();
        properties.setPartnerCode("partner");
        properties.setAccessKey("access");
        properties.setSecretKey("secret");
        properties.setBaseUrl("https://test-payment.momo.vn");

        RestClient.Builder builder = RestClient.builder().baseUrl(properties.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/refund"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"partnerCode\":\"partner\",\"orderId\":\"ref-1\",\"requestId\":\"ref-1\",\"amount\":499000,\"transId\":987654,\"resultCode\":0,\"message\":\"Successful.\"}",
                        MediaType.APPLICATION_JSON));

        MomoAdapter adapter = new MomoAdapter(properties, new ObjectMapper(), builder.build());
        var result = adapter.refundPayment(new RefundCommand(
                123456L, "987654", "123456", BigDecimal.valueOf(499000), "Saga compensation", "ref-1"));

        assertThat(result.success()).isTrue();
        assertThat(result.manualActionRequired()).isFalse();
        assertThat(result.providerRefundId()).isEqualTo("987654");
        server.verify();
    }

    @Test
    void queries_payment_status_extracting_real_trans_id_and_amount() {
        MomoProperties properties = new MomoProperties();
        properties.setPartnerCode("partner");
        properties.setAccessKey("access");
        properties.setSecretKey("secret");
        properties.setBaseUrl("https://test-payment.momo.vn");

        RestClient.Builder builder = RestClient.builder().baseUrl(properties.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/query"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"partnerCode\":\"partner\",\"orderId\":\"123456\",\"requestId\":\"query-123456\",\"amount\":499000,\"transId\":405060708,\"resultCode\":0,\"message\":\"Successful.\"}",
                        MediaType.APPLICATION_JSON));

        MomoAdapter adapter = new MomoAdapter(properties, new ObjectMapper(), builder.build());
        var info = adapter.getPaymentLinkInfo(123456L);

        assertThat(info.status()).isEqualTo("PAID");
        assertThat(info.providerTransactionId()).isEqualTo("405060708");
        assertThat(info.paidAmount()).isEqualByComparingTo(BigDecimal.valueOf(499000));
        server.verify();
    }
}
