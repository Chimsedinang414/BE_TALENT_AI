package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.in.PricingUseCase;
import com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort;
import com.searchjob.payment.domain.exception.PaymentException;
import com.searchjob.payment.domain.model.ItemType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/** Pure application service managing catalog pricing resolution and anti-tampering validation. */
public class PricingApplicationService implements PricingUseCase {

    private static final Logger log = LoggerFactory.getLogger(PricingApplicationService.class);
    private static final Duration ON_DEMAND_SYNC_COOLDOWN = Duration.ofSeconds(30);

    private final Map<String, BigDecimal> catalog = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> lastSyncAttemptAt = new AtomicReference<>();
    private final SubscriptionPlanCatalogPort subscriptionPlanCatalogPort;

    public PricingApplicationService() {
        this(null);
    }

    public PricingApplicationService(SubscriptionPlanCatalogPort subscriptionPlanCatalogPort) {
        this.subscriptionPlanCatalogPort = subscriptionPlanCatalogPort;
        initDefaultCatalog();
    }

    private void initDefaultCatalog() {
        registerPrice(ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("499000"));
        registerPrice(ItemType.SUBSCRIPTION, "4a7f01c8-8924-42b7-a38f-9a489d81d290", new BigDecimal("499000"));

        registerPrice(ItemType.SUBSCRIPTION, "PRO", new BigDecimal("1499000"));
        registerPrice(ItemType.SUBSCRIPTION, "7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e", new BigDecimal("1499000"));

        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDIT_10", new BigDecimal("100000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDITS_10", new BigDecimal("100000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "10", new BigDecimal("100000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDIT_50", new BigDecimal("450000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDITS_50", new BigDecimal("450000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "50", new BigDecimal("450000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDIT_100", new BigDecimal("800000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDITS_100", new BigDecimal("800000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "100", new BigDecimal("800000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDIT_500", new BigDecimal("3500000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "CREDITS_500", new BigDecimal("3500000"));
        registerPrice(ItemType.CV_VIEW_CREDITS, "500", new BigDecimal("3500000"));

        registerPrice(ItemType.JOB_BOOST, "BOOST_1_DAY", new BigDecimal("50000"));
        registerPrice(ItemType.JOB_BOOST, "1_DAY", new BigDecimal("50000"));
        registerPrice(ItemType.JOB_BOOST, "1", new BigDecimal("50000"));
        registerPrice(ItemType.JOB_BOOST, "BOOST_3_DAYS", new BigDecimal("120000"));
        registerPrice(ItemType.JOB_BOOST, "3_DAYS", new BigDecimal("120000"));
        registerPrice(ItemType.JOB_BOOST, "3", new BigDecimal("120000"));
        registerPrice(ItemType.JOB_BOOST, "BOOST_7_DAYS", new BigDecimal("250000"));
        registerPrice(ItemType.JOB_BOOST, "7_DAYS", new BigDecimal("250000"));
        registerPrice(ItemType.JOB_BOOST, "7", new BigDecimal("250000"));
        registerPrice(ItemType.JOB_BOOST, "BOOST_30_DAYS", new BigDecimal("800000"));
        registerPrice(ItemType.JOB_BOOST, "30_DAYS", new BigDecimal("800000"));
        registerPrice(ItemType.JOB_BOOST, "30", new BigDecimal("800000"));
    }

    @Override
    public void registerPrice(ItemType itemType, String itemId, BigDecimal price) {
        if (itemType == null || itemId == null || itemId.isBlank() || price == null) {
            return;
        }
        catalog.put(key(itemType, itemId), price);
    }

    @Override
    public boolean syncPlansFromCatalog() {
        if (subscriptionPlanCatalogPort == null) {
            return false;
        }
        lastSyncAttemptAt.set(Instant.now());
        try {
            List<SubscriptionPlanCatalogPort.PlanPriceEntry> entries = subscriptionPlanCatalogPort.fetchPurchasablePlans();
            if (entries == null || entries.isEmpty()) {
                return false;
            }
            int synced = 0;
            for (SubscriptionPlanCatalogPort.PlanPriceEntry entry : entries) {
                if (entry.price() == null || entry.price().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (entry.id() != null && !entry.id().isBlank()) {
                    registerPrice(ItemType.SUBSCRIPTION, entry.id(), entry.price());
                }
                if (entry.code() != null && !entry.code().isBlank()) {
                    registerPrice(ItemType.SUBSCRIPTION, entry.code(), entry.price());
                }
                synced++;
            }
            log.debug("Synced {} purchasable subscription plans from catalog port", synced);
            return synced > 0;
        } catch (Exception e) {
            log.warn("Unable to sync plans from subscription catalog port: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public BigDecimal resolvePrice(ItemType itemType, String itemId) {
        if (itemType == null || itemId == null || itemId.isBlank()) {
            throw new PaymentException("PRICE_INVALID_ITEM", "itemType and itemId are required to resolve price");
        }
        BigDecimal price = catalog.get(key(itemType, itemId));
        if (price != null) {
            return price;
        }

        if (itemType == ItemType.SUBSCRIPTION) {
            if (syncOnDemandIfDue()) {
                price = catalog.get(key(itemType, itemId));
                if (price != null) {
                    return price;
                }
            }
            throw new PaymentException("PLAN_NOT_FOUND",
                    "Subscription plan is not found or not purchasable: " + itemId);
        }

        return switch (itemType) {
            case CV_VIEW_CREDITS -> resolveCreditFallbackPrice(itemId);
            case JOB_BOOST -> new BigDecimal("250000");
            case SUBSCRIPTION -> throw new IllegalStateException("Unreachable");
        };
    }

    @Override
    public void validatePrice(ItemType itemType, String itemId, BigDecimal clientAmount) {
        BigDecimal officialPrice = resolvePrice(itemType, itemId);
        if (clientAmount != null && clientAmount.compareTo(officialPrice) != 0) {
            throw new PaymentException("PRICE_MISMATCH",
                    "Price tampering detected: client amount " + clientAmount
                            + " does not match catalog price " + officialPrice + " for item " + itemId);
        }
    }

    private boolean syncOnDemandIfDue() {
        Instant lastAttempt = lastSyncAttemptAt.get();
        if (lastAttempt != null
                && Duration.between(lastAttempt, Instant.now()).compareTo(ON_DEMAND_SYNC_COOLDOWN) < 0) {
            return false;
        }
        return syncPlansFromCatalog();
    }

    private BigDecimal resolveCreditFallbackPrice(String itemId) {
        try {
            long credits = Long.parseLong(itemId.replaceAll("[^0-9]", ""));
            if (credits > 0) {
                return BigDecimal.valueOf(credits * 10000L);
            }
        } catch (Exception ignored) {
            // Fall back to default credit pack price when itemId does not encode a numeric count.
        }
        return new BigDecimal("100000");
    }

    private String key(ItemType itemType, String itemId) {
        return itemType.name() + ":" + (itemId == null ? "" : itemId.trim().toLowerCase(Locale.ROOT));
    }
}
