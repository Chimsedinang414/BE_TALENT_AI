package com.searchjob.payment.gateway;

import com.searchjob.payment.exception.PaymentGatewayException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class PaymentGatewayRegistry {

    private final Map<String, PaymentGatewayPort> gateways;

    public PaymentGatewayRegistry(List<PaymentGatewayPort> gateways) {
        this.gateways = gateways.stream().collect(Collectors.toUnmodifiableMap(
                gateway -> normalize(gateway.getProviderName()),
                Function.identity()
        ));
    }

    public PaymentGatewayPort get(String provider) {
        PaymentGatewayPort gateway = gateways.get(normalize(provider));
        if (gateway == null) {
            throw new PaymentGatewayException("Unsupported payment provider: " + provider);
        }
        return gateway;
    }

    private String normalize(String provider) {
        return provider == null ? "" : provider.trim().toUpperCase(Locale.ROOT);
    }
}
