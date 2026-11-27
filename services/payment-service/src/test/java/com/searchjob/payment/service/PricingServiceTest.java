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
    @DisplayName("should dynamically sync plans from subscription-service and skip free 0-VND plans")
    void should_sync_plans_from_subscription_service() {
        org.springframework.web.client.RestClient.Builder builder = org.springframework.web.client.RestClient.builder();
        org.springframework.test.web.client.MockRestServiceServer server =
                org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();

        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("http://subscription-service:3009/api/v1/plans"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        """
                        [
                          {"id":"11111111-0000-0000-0000-000000000001","code":"FREE","price":0},
                          {"id":"aaaaaaaa-0000-0000-0000-000000000009","code":"ENTERPRISE","price":4999000}
                        ]
                        """,
                        org.springframework.http.MediaType.APPLICATION_JSON));

        PricingService syncedService = new PricingService(
                "http://subscription-service:3009",
                new com.fasterxml.jackson.databind.ObjectMapper(),
                builder.build());

        assertThat(syncedService.resolvePrice(ItemType.SUBSCRIPTION, "ENTERPRISE"))
                .isEqualByComparingTo(new BigDecimal("4999000"));
        assertThat(syncedService.resolvePrice(ItemType.SUBSCRIPTION, "aaaaaaaa-0000-0000-0000-000000000009"))
                .isEqualByComparingTo(new BigDecimal("4999000"));
        assertThatThrownBy(() -> syncedService.resolvePrice(ItemType.SUBSCRIPTION, "FREE"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
        server.verify();
    }

    @Test
    @DisplayName("should keep default catalog and throttle repeated syncs when subscription-service fails")
    void should_throttle_sync_when_subscription_service_unavailable() {
        org.springframework.web.client.RestClient.Builder builder = org.springframework.web.client.RestClient.builder();
        org.springframework.test.web.client.MockRestServiceServer server =
                org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();

        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("http://subscription-service:3009/api/v1/plans"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withServerError());

        PricingService degradedService = new PricingService(
                "http://subscription-service:3009",
                new com.fasterxml.jackson.databind.ObjectMapper(),
                builder.build());

        assertThatThrownBy(() -> degradedService.resolvePrice(ItemType.SUBSCRIPTION, "UNKNOWN_1"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
        assertThatThrownBy(() -> degradedService.resolvePrice(ItemType.SUBSCRIPTION, "UNKNOWN_2"))
                .isInstanceOf(PaymentException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PLAN_NOT_FOUND");
        assertThat(degradedService.resolvePrice(ItemType.SUBSCRIPTION, "BASIC"))
                .isEqualByComparingTo(new BigDecimal("499000"));
        server.verify();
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
