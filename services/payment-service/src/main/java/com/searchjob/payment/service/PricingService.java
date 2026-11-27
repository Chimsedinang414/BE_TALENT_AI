package com.searchjob.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.exception.PaymentException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class PricingService {

    private static final Logger log = LoggerFactory.getLogger(PricingService.class);
    private static final Duration ON_DEMAND_SYNC_COOLDOWN = Duration.ofSeconds(30);

    private final Map<String, BigDecimal> catalog = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> lastSyncAttemptAt = new AtomicReference<>();
    private final String subscriptionServiceUrl;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public PricingService() {
        this("", new ObjectMapper().findAndRegisterModules());
    }

    @Autowired
    public PricingService(
            @Value("${payment.pricing.subscription-service-url:}") String subscriptionServiceUrl,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this(subscriptionServiceUrl, objectMapper, buildDefaultRestClient());
    }

    PricingService(String subscriptionServiceUrl, ObjectMapper objectMapper, RestClient restClient) {
        this.subscriptionServiceUrl = subscriptionServiceUrl == null ? "" : subscriptionServiceUrl.trim();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.restClient = restClient;
        initDefaultCatalog();
    }

    private static RestClient buildDefaultRestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    private void initDefaultCatalog() {
        // Đồng bộ 1:1 với các gói trả phí mặc định trong subscription-service (V1__initial_subscription_schema.sql)
        register(ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("499000"));
        register(ItemType.SUBSCRIPTION, "4a7f01c8-8924-42b7-a38f-9a489d81d290", new BigDecimal("499000"));

        register(ItemType.SUBSCRIPTION, "PRO", new BigDecimal("1499000"));
        register(ItemType.SUBSCRIPTION, "7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e", new BigDecimal("1499000"));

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
        if (itemType == null || itemId == null || itemId.isBlank() || price == null) {
            return;
        }
        catalog.put(key(itemType, itemId), price);
    }

    /**
     * Đồng bộ định kỳ danh mục gói trả phí từ subscription-service (GET /api/v1/plans)
     * để giá bán và mã gói luôn khớp trước khi tạo đơn hàng.
     */
    @Scheduled(fixedDelayString = "${payment.pricing.sync-interval-ms:300000}")
    public boolean syncPlansFromSubscriptionService() {
        if (subscriptionServiceUrl.isBlank()) {
            return false;
        }
        lastSyncAttemptAt.set(Instant.now());
        String baseUrl = subscriptionServiceUrl.endsWith("/")
                ? subscriptionServiceUrl.substring(0, subscriptionServiceUrl.length() - 1)
                : subscriptionServiceUrl;
        try {
            String body = restClient.get()
                    .uri(baseUrl + "/api/v1/plans")
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return false;
            }
            JsonNode plans = objectMapper.readTree(body);
            if (!plans.isArray()) {
                return false;
            }
            int synced = 0;
            for (JsonNode plan : plans) {
                String id = plan.path("id").asText("").trim();
                String code = plan.path("code").asText("").trim();
                if (!plan.hasNonNull("price")) {
                    continue;
                }
                BigDecimal price = new BigDecimal(plan.get("price").asText());
                if (price.compareTo(BigDecimal.ZERO) <= 0) {
                    // Không đưa gói FREE (0 VND) vào danh mục thanh toán
                    continue;
                }
                if (!id.isBlank()) {
                    register(ItemType.SUBSCRIPTION, id, price);
                }
                if (!code.isBlank()) {
                    register(ItemType.SUBSCRIPTION, code, price);
                }
                synced++;
            }
            log.debug("Synced {} purchasable subscription plans from {}", synced, baseUrl);
            return synced > 0;
        } catch (Exception e) {
            log.warn("Unable to sync plans from subscription-service ({}): {}", baseUrl, e.getMessage());
            return false;
        }
    }

    private boolean syncOnDemandIfDue() {
        Instant lastAttempt = lastSyncAttemptAt.get();
        if (lastAttempt != null
                && Duration.between(lastAttempt, Instant.now()).compareTo(ON_DEMAND_SYNC_COOLDOWN) < 0) {
            return false;
        }
        return syncPlansFromSubscriptionService();
    }

    public BigDecimal resolvePrice(ItemType itemType, String itemId) {
        if (itemType == null || itemId == null || itemId.isBlank()) {
            throw new PaymentException("PRICE_INVALID_ITEM", "itemType and itemId are required to resolve price");
        }
        BigDecimal price = catalog.get(key(itemType, itemId));
        if (price != null) {
            return price;
        }

        if (itemType == ItemType.SUBSCRIPTION) {
            // Avoid repeated blocking HTTP sync calls on consecutive unknown plan lookups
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
            case SUBSCRIPTION -> throw new IllegalStateException("Unreachable");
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
