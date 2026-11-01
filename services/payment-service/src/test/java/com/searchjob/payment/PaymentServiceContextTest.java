package com.searchjob.payment;

import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class PaymentServiceContextTest {

    @Autowired
    private PaymentGatewayRegistry gatewayRegistry;

    @Test
    void registers_all_payment_providers() {
        assertThat(gatewayRegistry.get("PAYOS").getProviderName()).isEqualTo("PAYOS");
        assertThat(gatewayRegistry.get("MOMO").getProviderName()).isEqualTo("MOMO");
        assertThat(gatewayRegistry.get("ZALOPAY").getProviderName()).isEqualTo("ZALOPAY");
    }
}
