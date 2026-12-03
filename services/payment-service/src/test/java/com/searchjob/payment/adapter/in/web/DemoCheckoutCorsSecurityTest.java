package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.config.DemoCheckoutProperties;
import com.searchjob.payment.config.SecurityConfig;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.security.JwtAuthenticator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DemoCheckoutController.class)
@Import({SecurityConfig.class, DemoCheckoutCorsSecurityTest.TestBeans.class})
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "payment.demo-checkout.enabled=true",
        "payment.demo-checkout.public-base-url=https://api.talentai.me",
        "payment.demo-checkout.signing-secret=demo-cors-test-secret"
})
class DemoCheckoutCorsSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoCheckoutTokenHelper tokenHelper;

    @MockitoBean
    private OrderUseCases orderUseCases;

    @MockitoBean
    private PaymentWebhookUseCase paymentWebhookUseCase;

    @ParameterizedTest
    @ValueSource(strings = {
            "https://api.talentai.me",
            "http://api.talentai.me",
            "http://54.169.10.20:8000",
            "null"
    })
    void allows_mobile_form_post_from_any_origin_on_demo_checkout_confirm(String origin) throws Exception {
        long orderCode = 9224199001122L;
        Order order = new Order(
                UUID.randomUUID(),
                orderCode,
                UUID.randomUUID(),
                ItemType.SUBSCRIPTION,
                "BASIC",
                new BigDecimal("499000.00"),
                "VND",
                "Thanh toan goi BASIC",
                OrderStatus.PENDING,
                "https://api.talentai.me/api/v1/webhooks/demo-checkout",
                "https://api.qrserver.com/qr",
                Instant.now().plus(15, ChronoUnit.MINUTES)
        );
        order.setPaymentProvider("MOMO");
        order.setProviderOrderId("momo-demo-" + orderCode);
        when(orderUseCases.findOrderByOrderCode(orderCode)).thenReturn(Optional.of(order));

        String returnUrl = "https://talentai.me/recruiter/billing/success";
        String cancelUrl = "https://talentai.me/recruiter/billing/cancel";
        String sig = tokenHelper.sign(orderCode, new BigDecimal("499000"), returnUrl, cancelUrl);

        mockMvc.perform(post("/api/v1/webhooks/demo-checkout/confirm")
                        .header("Origin", origin)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("orderCode", String.valueOf(orderCode))
                        .param("amount", "499000")
                        .param("returnUrl", returnUrl)
                        .param("cancelUrl", cancelUrl)
                        .param("sig", sig)
                        .param("action", "PAID"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Invalid CORS request"))))
                .andExpect(content().string(containsString("Thanh toán thành công")));
    }

    @Test
    void still_blocks_disallowed_origin_on_authenticated_order_endpoints() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .header("Origin", "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Invalid CORS request")));
    }

    @TestConfiguration
    static class TestBeans {

        @Bean
        JwtAuthenticator jwtAuthenticator() {
            return new JwtAuthenticator("dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==");
        }

        @Bean
        DemoCheckoutProperties demoCheckoutProperties() {
            DemoCheckoutProperties props = new DemoCheckoutProperties();
            props.setEnabled(true);
            props.setPublicBaseUrl("https://api.talentai.me");
            props.setSigningSecret("demo-cors-test-secret");
            return props;
        }

        @Bean
        VietQrProperties vietQrProperties() {
            return new VietQrProperties();
        }

        @Bean
        DemoCheckoutTokenHelper demoCheckoutTokenHelper(
                DemoCheckoutProperties demoProps,
                VietQrProperties vietQrProps) {
            return new DemoCheckoutTokenHelper(demoProps, vietQrProps, "");
        }
    }
}
