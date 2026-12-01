package com.searchjob.payment.application.port.in;

import com.searchjob.payment.domain.model.ItemType;

import java.math.BigDecimal;

/** Inbound port for resolving and validating catalog item prices server-side. */
public interface PricingUseCase {

    BigDecimal resolvePrice(ItemType itemType, String itemId);

    void validatePrice(ItemType itemType, String itemId, BigDecimal clientAmount);

    void registerPrice(ItemType itemType, String itemId, BigDecimal price);

    boolean syncPlansFromCatalog();
}
