package com.searchjob.payment.adapter.out.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SubscriptionCatalogRestAdapterTest {

    @Test
    void capturesHotAllowanceAndDurationFromActualCatalogShape() {
        RestClient.Builder builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://subscription-service:3009/api/v1/plans")).andRespond(withSuccess("""
                [{"id":"4a7f01c8-8924-42b7-a38f-9a489d81d290","code":"BASIC","name":"Basic",
                  "price":499000,"currency":"VND","durationDays":30,
                  "features":{"HOT_POSTS":10,"AI_MATCHING":true,"MAX_POSTS":"UNLIMITED"}}]
                """,MediaType.APPLICATION_JSON));
        var adapter=new SubscriptionCatalogRestAdapter("http://subscription-service:3009",new ObjectMapper(),builder.build());
        var plan=adapter.planForPurchase("BASIC");
        assertThat(plan.durationDays()).isEqualTo(30);
        assertThat(plan.features()).containsEntry("HOT_POSTS","10").containsEntry("AI_MATCHING","true");
        assertThat(plan.price()).isEqualByComparingTo("499000");server.verify();
    }

    @Test
    @DisplayName("should fetch purchasable subscription plans and skip 0-VND free plans")
    void should_fetch_purchasable_plans() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("http://subscription-service:3009/api/v1/plans"))
                .andRespond(withSuccess(
                        """
                        [
                          {"id":"11111111-0000-0000-0000-000000000001","code":"FREE","price":0},
                          {"id":"aaaaaaaa-0000-0000-0000-000000000009","code":"ENTERPRISE","price":4999000}
                        ]
                        """,
                        MediaType.APPLICATION_JSON));

        SubscriptionCatalogRestAdapter adapter = new SubscriptionCatalogRestAdapter(
                "http://subscription-service:3009", new ObjectMapper(), builder.build());

        List<SubscriptionPlanCatalogPort.PlanPriceEntry> entries = adapter.fetchPurchasablePlans();

        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).code()).isEqualTo("ENTERPRISE");
        assertThat(entries.get(0).price()).isEqualByComparingTo(new BigDecimal("4999000"));
        server.verify();
    }

    @Test
    @DisplayName("should throw when subscription-service responds with error")
    void should_throw_when_subscription_service_errors() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("http://subscription-service:3009/api/v1/plans"))
                .andRespond(withServerError());

        SubscriptionCatalogRestAdapter adapter = new SubscriptionCatalogRestAdapter(
                "http://subscription-service:3009", new ObjectMapper(), builder.build());

        assertThatThrownBy(adapter::fetchPurchasablePlans)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to fetch plans");
        server.verify();
    }
}
