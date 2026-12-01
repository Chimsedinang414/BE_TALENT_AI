package com.searchjob.payment.application.port.out;

/** Outbound port for resolving a concrete PaymentGatewayPort by provider name or alias. */
public interface PaymentGatewayResolverPort {
    PaymentGatewayPort get(String provider);
}
