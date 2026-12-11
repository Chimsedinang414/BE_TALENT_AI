package com.searchjob.payment.adapter.out.gateway;

import com.searchjob.payment.application.port.out.PaymentGatewayPort;
import com.searchjob.payment.application.port.out.PaymentGatewayResolverPort;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Registry adapter resolving {@link PaymentGatewayPort} implementations by provider name or alias. */
@Component
public class PaymentGatewayRegistry implements PaymentGatewayResolverPort {

    private final Map<String, PaymentGatewayPort> gateways;

    public PaymentGatewayRegistry(List<PaymentGatewayPort> gateways) {
        Map<String, PaymentGatewayPort> map = new HashMap<>();
        for (PaymentGatewayPort gateway : gateways) {
            String name = normalize(gateway.getProviderName());
            map.put(name, gateway);
            if ("VNPAY".equals(name)) {
                map.put("VIETQR", gateway);
                map.put("BANK", gateway);
                map.put("BANK_QR", gateway);
                map.put("PAYOS", gateway);
            }
        }
        this.gateways = Collections.unmodifiableMap(map);
    }

    @Override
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
