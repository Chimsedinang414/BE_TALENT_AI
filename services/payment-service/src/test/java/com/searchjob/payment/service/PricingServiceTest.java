package com.searchjob.payment.service;

import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.exception.PaymentException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingServiceTest {

    private PricingService pricingService;

    @BeforeEach
    void setUp() {
        pricingService = new PricingService();
    }

    @Test
    @DisplayName("should resolve preconfigured subscription packages correctly")
    void should_resolve_preconfigured_subscription_packages() {
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "BASIC"))
                .isEqualByComparingTo(new BigDecimal("499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "PRO"))
                .isEqualByComparingTo(new BigDecimal("1499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "ENTERPRISE"))
                .isEqualByComparingTo(new BigDecimal("4999000"));

        // Aliases
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "plan-basic"))
                .isEqualByComparingTo(new BigDecimal("499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "plan-pro"))
                .isEqualByComparingTo(new BigDecimal("1499000"));
        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "plan-enterprise"))
                .isEqualByComparingTo(new BigDecimal("4999000"));
    }

    @Test
    @DisplayName("should resolve CV view credits packages correctly")
    void should_resolve_cv_view_credits_packages() {
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_10"))
                .isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_50"))
                .isEqualByComparingTo(new BigDecimal("450000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_100"))
                .isEqualByComparingTo(new BigDecimal("800000"));
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "CREDIT_500"))
                .isEqualByComparingTo(new BigDecimal("3500000"));

        // Fallback calculation for custom numeric credits
        assertThat(pricingService.resolvePrice(ItemType.CV_VIEW_CREDITS, "20_credits"))
                .isEqualByComparingTo(new BigDecimal("200000"));
    }

    @Test
    @DisplayName("should resolve job boost packages correctly")
    void should_resolve_job_boost_packages() {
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
    @DisplayName("should allow registering custom items dynamically")
    void should_register_and_resolve_custom_item() {
        pricingService.register(ItemType.SUBSCRIPTION, "CUSTOM_VIP", new BigDecimal("9999000"));

        assertThat(pricingService.resolvePrice(ItemType.SUBSCRIPTION, "CUSTOM_VIP"))
                .isEqualByComparingTo(new BigDecimal("9999000"));
    }

    @Test
    @DisplayName("should throw PaymentException when itemType or itemId is null or blank")
    void should_throw_when_invalid_parameters() {
        assertThatThrownBy(() -> pricingService.resolvePrice(null, "BASIC"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_INVALID_ITEM");

        assertThatThrownBy(() -> pricingService.resolvePrice(ItemType.SUBSCRIPTION, null))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_INVALID_ITEM");

        assertThatThrownBy(() -> pricingService.resolvePrice(ItemType.SUBSCRIPTION, "   "))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_INVALID_ITEM");
    }

    @Test
    @DisplayName("validatePrice should pass when client amount matches catalog price")
    void should_pass_validation_when_amount_matches_catalog() {
        assertThatCode(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("499000")
        )).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("validatePrice should allow null client amount for server-driven pricing")
    void should_allow_null_client_amount() {
        assertThatCode(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", null
        )).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("validatePrice should throw PRICE_MISMATCH when price tampering is detected")
    void should_throw_when_price_tampering_detected() {
        assertThatThrownBy(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("1000")
        ))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_MISMATCH")
                .hasMessageContaining("Price tampering detected");

        assertThatThrownBy(() -> pricingService.validatePrice(
                ItemType.SUBSCRIPTION, "BASIC", new BigDecimal("500000")
        ))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PRICE_MISMATCH");
    }
}
