package com.searchjob.payment;

import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestExecutionListeners({
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class
})
class PaymentServiceContextTest {

    @Autowired
    private PaymentGatewayRegistry gatewayRegistry;

    @Test
    void registers_all_payment_providers() {
        assertThat(gatewayRegistry.get("VIETQR").getProviderName()).isEqualTo("VIETQR");
        assertThat(gatewayRegistry.get("BANK").getProviderName()).isEqualTo("VIETQR");
        assertThat(gatewayRegistry.get("BANK_QR").getProviderName()).isEqualTo("VIETQR");
        assertThat(gatewayRegistry.get("MOMO").getProviderName()).isEqualTo("MOMO");
        assertThat(gatewayRegistry.get("ZALOPAY").getProviderName()).isEqualTo("ZALOPAY");
    }
}
