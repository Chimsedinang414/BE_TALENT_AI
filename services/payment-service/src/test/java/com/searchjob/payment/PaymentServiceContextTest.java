package com.searchjob.payment;

import com.searchjob.payment.adapter.out.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.application.port.in.PricingUseCase;
import com.searchjob.payment.application.port.in.ProcessOutboxUseCase;
import com.searchjob.payment.application.port.in.RefundUseCases;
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

    @Autowired
    private OrderUseCases orderUseCases;

    @Autowired
    private PaymentWebhookUseCase paymentWebhookUseCase;

    @Autowired
    private RefundUseCases refundUseCases;

    @Autowired
    private PricingUseCase pricingUseCase;

    @Autowired
    private ProcessOutboxUseCase processOutboxUseCase;

    @Test
    void registers_all_payment_providers_and_use_cases() {
        assertThat(gatewayRegistry.get("VIETQR").getProviderName()).isEqualTo("VIETQR");
        assertThat(gatewayRegistry.get("BANK").getProviderName()).isEqualTo("VIETQR");
        assertThat(gatewayRegistry.get("BANK_QR").getProviderName()).isEqualTo("VIETQR");
        assertThat(gatewayRegistry.get("MOMO").getProviderName()).isEqualTo("MOMO");
        assertThat(gatewayRegistry.get("ZALOPAY").getProviderName()).isEqualTo("ZALOPAY");
        assertThat(gatewayRegistry.get("CASSO").getProviderName()).isEqualTo("CASSO");
        assertThat(orderUseCases).isNotNull();
        assertThat(paymentWebhookUseCase).isNotNull();
        assertThat(refundUseCases).isNotNull();
        assertThat(pricingUseCase).isNotNull();
        assertThat(processOutboxUseCase).isNotNull();

        // Exercise H2 native outbox poll (FOR UPDATE SKIP LOCKED) and cleanup queries
        processOutboxUseCase.processPendingOutboxEvents();
        processOutboxUseCase.cleanupPublishedOutboxEvents();
        orderUseCases.purgeExpiredIdempotencyKeys();
    }
}
