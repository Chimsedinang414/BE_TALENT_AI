package com.searchjob.payment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Refuses to boot production when the demo checkout flag is left on. */
@Component
@Profile("prod")
public class DemoCheckoutStartupGuard {

    public DemoCheckoutStartupGuard(
            @Value("${payment.demo-checkout.enabled:false}") boolean demoCheckoutEnabled) {
        if (demoCheckoutEnabled) {
            throw new IllegalStateException(
                    "PAYMENT_DEMO_MODE must be false when the prod profile is active");
        }
    }
}
