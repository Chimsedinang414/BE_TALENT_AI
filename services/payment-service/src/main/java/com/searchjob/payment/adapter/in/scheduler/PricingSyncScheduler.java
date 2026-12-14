package com.searchjob.payment.adapter.in.scheduler;

import com.searchjob.payment.application.port.in.PricingUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Inbound scheduler adapter synchronizing plan pricing from subscription-service. */
@Component
@ConditionalOnProperty(name = "payment.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class PricingSyncScheduler {

    private final PricingUseCase pricingUseCase;

    public PricingSyncScheduler(PricingUseCase pricingUseCase) {
        this.pricingUseCase = pricingUseCase;
    }

    @Scheduled(fixedDelayString = "${payment.pricing.sync-interval-ms:1800000}")
    public void syncCatalog() {
        pricingUseCase.syncPlansFromCatalog();
    }
}
