package com.searchjob.payment.application.port.out;

import java.math.BigDecimal;
import java.util.List;

/** Outbound port for fetching purchasable subscription plan prices from subscription-service. */
public interface SubscriptionPlanCatalogPort {

    record PlanPriceEntry(String id, String code, BigDecimal price) {
    }

    List<PlanPriceEntry> fetchPurchasablePlans();
}
