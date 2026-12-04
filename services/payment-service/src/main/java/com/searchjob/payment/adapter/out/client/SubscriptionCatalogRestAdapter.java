package com.searchjob.payment.adapter.out.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Outbound REST client adapter fetching purchasable plan prices from {@code subscription-service}. */
@Component
public class SubscriptionCatalogRestAdapter implements SubscriptionPlanCatalogPort {

    private final String subscriptionServiceUrl;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Autowired
    public SubscriptionCatalogRestAdapter(
            @Value("${payment.pricing.subscription-service-url:}") String subscriptionServiceUrl,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this(subscriptionServiceUrl, objectMapper, buildDefaultRestClient());
    }

    public SubscriptionCatalogRestAdapter(String subscriptionServiceUrl, ObjectMapper objectMapper, RestClient restClient) {
        this.subscriptionServiceUrl = subscriptionServiceUrl == null ? "" : subscriptionServiceUrl.trim();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.restClient = restClient;
    }

    @Override
    public com.searchjob.payment.domain.model.PurchasedPlan planForPurchase(String itemId) {
        if (subscriptionServiceUrl.isBlank()) throw new IllegalStateException("Subscription catalog URL is required");
        String body;
        try {
            body = restClient.get().uri(subscriptionServiceUrl.replaceAll("/+$", "") + "/api/v1/plans")
                    .retrieve().body(String.class);
        } catch (org.springframework.web.client.RestClientException ex) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"PLAN_CATALOG_UNAVAILABLE",ex);
        }
        try {
            for (JsonNode plan : objectMapper.readTree(body)) {
                if (!itemId.equalsIgnoreCase(plan.path("id").asText())
                        && !itemId.equalsIgnoreCase(plan.path("code").asText())) continue;
                BigDecimal price = new BigDecimal(plan.path("price").asText());
                if (!plan.path("isActive").asBoolean(plan.path("active").asBoolean(true)) || price.signum() <= 0)
                    throw new com.searchjob.payment.domain.exception.PaymentException("PLAN_NOT_FOUND","Plan is not purchasable");
                var features = new java.util.LinkedHashMap<String, String>();
                if (plan.path("features").isObject()) {
                    plan.path("features").fields().forEachRemaining(entry ->
                            features.put(entry.getKey(), entry.getValue().asText()));
                } else {
                    for (JsonNode feature : plan.path("features"))
                        features.put(feature.path("featureKey").asText(), feature.path("limitValue").asText());
                }
                int duration = plan.path("durationDays").asInt();
                if (duration <= 0 || !features.containsKey("HOT_POSTS"))
                    throw new IllegalStateException("Plan terms are incomplete; deploy subscription migrations first");
                if (!"VND".equals(plan.path("currency").asText("VND")))
                    throw new com.searchjob.payment.domain.exception.PaymentException("PLAN_CURRENCY_UNSUPPORTED","Only VND plans are supported");
                return new com.searchjob.payment.domain.model.PurchasedPlan(
                        java.util.UUID.fromString(plan.path("id").asText()), plan.path("code").asText(),
                        plan.path("name").asText(), price, plan.path("currency").asText("VND"), duration, features);
            }
            throw new com.searchjob.payment.domain.exception.PaymentException("PLAN_NOT_FOUND","Subscription plan not found: " + itemId);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Invalid subscription catalog response", ex);
        }
    }

    private static RestClient buildDefaultRestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public List<PlanPriceEntry> fetchPurchasablePlans() {
        if (subscriptionServiceUrl.isBlank()) {
            return List.of();
        }
        String baseUrl = subscriptionServiceUrl.endsWith("/")
                ? subscriptionServiceUrl.substring(0, subscriptionServiceUrl.length() - 1)
                : subscriptionServiceUrl;

        try {
            String body = restClient.get()
                    .uri(baseUrl + "/api/v1/plans")
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return List.of();
            }
            JsonNode plans = objectMapper.readTree(body);
            if (!plans.isArray()) {
                return List.of();
            }
            List<PlanPriceEntry> entries = new ArrayList<>();
            for (JsonNode plan : plans) {
                if (!plan.hasNonNull("price")) {
                    continue;
                }
                String id = plan.path("id").asText("").trim();
                String code = plan.path("code").asText("").trim();
                BigDecimal price = new BigDecimal(plan.get("price").asText());
                if (price.compareTo(BigDecimal.ZERO) > 0) {
                    entries.add(new PlanPriceEntry(id, code, price));
                }
            }
            return entries;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to fetch plans from subscription-service (" + baseUrl + ")", e);
        }
    }
}
