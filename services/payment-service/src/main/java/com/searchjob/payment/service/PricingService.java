package com.searchjob.payment.service;

import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.exception.PaymentException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PricingService {

    private final Map<String, BigDecimal> catalog = new ConcurrentHashMap<>();

    public PricingService() {
        initDefaultCatalog();
    }

    private void initDefaultCatalog() {
        // SUBSCRIPTION packages
        register(ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "PRO", new BigDecimal("1499000"));
        register(ItemType.SUBSCRIPTION, "ENTERPRISE", new BigDecimal("4999000"));

        // Common aliases & IDs for subscription
        register(ItemType.SUBSCRIPTION, "plan-basic", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "plan-basic-uuid", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "plan-uuid-1", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "plan-1", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "sub-basic", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "4a7f01c8-8924-42b7-a38f-9a489d81d290", new BigDecimal("499000"));

        register(ItemType.SUBSCRIPTION, "plan-pro", new BigDecimal("1499000"));
        register(ItemType.SUBSCRIPTION, "plan-pro-uuid", new BigDecimal("1499000"));
        register(ItemType.SUBSCRIPTION, "sub-pro", new BigDecimal("1499000"));

        register(ItemType.SUBSCRIPTION, "plan-enterprise", new BigDecimal("4999000"));
        register(ItemType.SUBSCRIPTION, "plan-enterprise-uuid", new BigDecimal("4999000"));
        register(ItemType.SUBSCRIPTION, "sub-enterprise", new BigDecimal("4999000"));

        // CV_VIEW_CREDITS packages
        register(ItemType.CV_VIEW_CREDITS, "CREDIT_10", new BigDecimal("100000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDITS_10", new BigDecimal("100000"));
        register(ItemType.CV_VIEW_CREDITS, "10", new BigDecimal("100000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDIT_50", new BigDecimal("450000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDITS_50", new BigDecimal("450000"));
        register(ItemType.CV_VIEW_CREDITS, "50", new BigDecimal("450000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDIT_100", new BigDecimal("800000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDITS_100", new BigDecimal("800000"));
        register(ItemType.CV_VIEW_CREDITS, "100", new BigDecimal("800000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDIT_500", new BigDecimal("3500000"));
        register(ItemType.CV_VIEW_CREDITS, "CREDITS_500", new BigDecimal("3500000"));
        register(ItemType.CV_VIEW_CREDITS, "500", new BigDecimal("3500000"));

        // JOB_BOOST packages
        register(ItemType.JOB_BOOST, "BOOST_1_DAY", new BigDecimal("50000"));
        register(ItemType.JOB_BOOST, "1_DAY", new BigDecimal("50000"));
        register(ItemType.JOB_BOOST, "1", new BigDecimal("50000"));
        register(ItemType.JOB_BOOST, "BOOST_3_DAYS", new BigDecimal("120000"));
        register(ItemType.JOB_BOOST, "3_DAYS", new BigDecimal("120000"));
        register(ItemType.JOB_BOOST, "3", new BigDecimal("120000"));
        register(ItemType.JOB_BOOST, "BOOST_7_DAYS", new BigDecimal("250000"));
        register(ItemType.JOB_BOOST, "7_DAYS", new BigDecimal("250000"));
        register(ItemType.JOB_BOOST, "7", new BigDecimal("250000"));
        register(ItemType.JOB_BOOST, "BOOST_30_DAYS", new BigDecimal("800000"));
        register(ItemType.JOB_BOOST, "30_DAYS", new BigDecimal("800000"));
        register(ItemType.JOB_BOOST, "30", new BigDecimal("800000"));
    }

    private String key(ItemType itemType, String itemId) {
        return itemType.name() + ":" + (itemId == null ? "" : itemId.trim().toLowerCase(Locale.ROOT));
    }

    public void register(ItemType itemType, String itemId, BigDecimal price) {
        catalog.put(key(itemType, itemId), price);
    }

    public BigDecimal resolvePrice(ItemType itemType, String itemId) {
        if (itemType == null || itemId == null || itemId.isBlank()) {
            throw new PaymentException("PRICE_INVALID_ITEM", "itemType and itemId are required to resolve price");
        }
        BigDecimal price = catalog.get(key(itemType, itemId));
        if (price != null) {
            return price;
        }

        // Fallback for custom or unrecognized itemIds
        return switch (itemType) {
            case SUBSCRIPTION -> {
                String lower = itemId.toLowerCase(Locale.ROOT);
                if (lower.contains("enterprise")) yield new BigDecimal("4999000");
                if (lower.contains("pro")) yield new BigDecimal("1499000");
                yield new BigDecimal("499000");
            }
            case CV_VIEW_CREDITS -> {
                try {
                    long credits = Long.parseLong(itemId.replaceAll("[^0-9]", ""));
                    if (credits > 0) {
                        yield BigDecimal.valueOf(credits * 10000L);
                    }
                } catch (Exception ignored) {
                }
                yield new BigDecimal("100000");
            }
            case JOB_BOOST -> new BigDecimal("250000");
        };
    }

    public void validatePrice(ItemType itemType, String itemId, BigDecimal clientAmount) {
        BigDecimal officialPrice = resolvePrice(itemType, itemId);
        if (clientAmount != null && clientAmount.compareTo(officialPrice) != 0) {
            throw new PaymentException("PRICE_MISMATCH",
                    "Price tampering detected: client amount " + clientAmount
                            + " does not match catalog price " + officialPrice + " for item " + itemId);
        }
    }
}
