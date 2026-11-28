package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort;
import com.searchjob.payment.domain.exception.PaymentException;
import com.searchjob.payment.domain.model.ItemType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingApplicationServiceTest {

    private PricingApplicationService pricingService;

    @BeforeEach
    void setUp() {
        pricingService = new PricingApplicationService();
    }

    @Test
    @DisplayName("should resolve preconfigured subscription packages correctly")
    void should_resolve_preconfigured_subscription_packages() {
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "BASIC"))
                .isEqualByComparingTo(new BigDecimal("499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "PRO"))
                .isEqualByComparingTo(new BigDecimal("1499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "4a7f01c8-8924-42b7-a38f-9a489d81d290"))
                .isEqualByComparingTo(new BigDecimal("499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "7b8c9d0e-1f2a-3b4c-5d6e-7f8a9b0c1d2e"))
                .isEqualByComparingTo(new BigDecimal("1499000"));
    }

    @Test
    @DisplayName("should reject unknown or unsynced subscription plans with PLAN_NOT_FOUND")
    void should_reject_unknown_subscription_plan() {
        assertThatThrownBy(() -> pricingService.resolvePrice(ItemType.SUBSCRIPTION, "plan-basic"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
        assertThatThrownBy(() -> pricingService.resolvePrice(ItemType.SUBSCRIPTION, "ENTERPRISE"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
    }

    @Test
    @DisplayName("should dynamically sync plans from catalog port and skip free 0-VND plans")
    void should_sync_plans_from_catalog_port() {
        SubscriptionPlanCatalogPort port = () -> List.of(
                new SubscriptionPlanCatalogPort.PlanPriceEntry("11111111-0000-0000-0000-000000000001", "FREE", BigDecimal.ZERO),
                new SubscriptionPlanCatalogPort.PlanPriceEntry("aaaaaaaa-0000-0000-0000-000000000009", "ENTERPRISE", new BigDecimal("4999000"))
        );

        PricingApplicationService syncedService = new PricingApplicationService(port);

        assertThat(syncedService.resolvePrice(ItemType.SUBSCRIPTION, "ENTERPRISE"))
                .isEqualByComparingTo(new BigDecimal("4999000"));
        assertThat(syncedService.resolvePrice(ItemType.SUBSCRIPTION, "aaaaaaaa-0000-0000-0000-000000000009"))
                .isEqualByComparingTo(new BigDecimal("4999000"));
        assertThatThrownBy(() -> syncedService.resolvePrice(ItemType.SUBSCRIPTION, "FREE"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
    }

    @Test
    @DisplayName("should keep default catalog and throttle repeated syncs when catalog port fails")
    void should_throttle_sync_when_catalog_port_fails() {
        AtomicInteger calls = new AtomicInteger();
        SubscriptionPlanCatalogPort failingPort = () -> {
            calls.incrementAndGet();
            throw new IllegalStateException("Subscription service unavailable");
        };

        PricingApplicationService degradedService = new PricingApplicationService(failingPort);

        assertThatThrownBy(() -> degradedService.resolvePrice(ItemType.SUBSCRIPTION, "UNKNOWN_1"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
        assertThatThrownBy(() -> degradedService.resolvePrice(ItemType.SUBSCRIPTION, "UNKNOWN_2"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");

        assertThat(calls.get()).isEqualTo(1);
        assertThat(degradedService.resolvePrice(ItemType.SUBSCRIPTION, "BASIC"))
                .isEqualByComparingTo(new BigDecimal("499000"));
    }

    @Test
    @DisplayName("should resolve CV view credits and job boost packages correctly")
    void should_resolve_addon_packages() {
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_10"))
                .isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_50"))
                .isEqualByComparingTo(new BigDecimal("450000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_100"))
                .isEqualByComparingTo(new BigDecimal("800000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_500"))
                .isEqualByComparingTo(new BigDecimal("3500000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "20_credits"))
                .isEqualByComparingTo(new BigDecimal("200000"));

        assertThat(pricingService.resolvePrice(ItemType.JOB_BOOST, "BOOST_1_DAY"))
                .isEqualByComparingTo(new BigDecimal("50000"));
        assertThat(pricingService.resolvePrice(ItemType.JOB_BOOST, "BOOST_3_DAYS"))
                .isEqualByComparingTo(new BigDecimal("120000"));
        assertThat(pricingService.resolvePrice(ItemType.JOB_BOOST, "BOOST_7_DAYS"))
                .isEqualByComparingTo(new BigDecimal("250000"));
        assertThat(pricingService.resolvePrice(ItemType.JOB_BOOST, "BOOST_30_DAYS"))
                .isEqualByComparingTo(new BigDecimal("800000"));
    }

    @Test
    @DisplayName("should allow registering custom items and enforce price validation")
    void should_register_custom_items_and_validate_price() {
        pricingService.registerPrice(ItemType.SUBSCRIPTION, "CUSTOM_VIP", new BigDecimal("9999000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "CUSTOM_VIP"))
                .isEqualByComparingTo(new BigDecimal("9999000"));

        assertThatThrownBy(() -> pricingService.resolvePrice(null, "BASIC"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_INVALID_ITEM");
        assertThatThrownBy(() -> pricingService.resolvePrice(ItemType.SUBSCRIPTION, "   "))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_INVALID_ITEM");

        assertThatCode(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("499000"))).doesNotThrowAnyException();
        assertThatCode(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", null)).doesNotThrowAnyException();

        assertThatThrownBy(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("1000")))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_MISMATCH")
                .hasMessageContaining("Price tampering detected");
    }
}
