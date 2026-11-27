package com.searchjob.payment.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenApiConfigTest {

    @Test
    @DisplayName("should configure OpenAPI with payment metadata, security scheme, and tags")
    void shouldConfigureOpenApiProperly() {
        OpenApiConfig config = new OpenApiConfig();
        OpenAPI openAPI = config.paymentServiceOpenApi(3008);

        assertNotNull(openAPI);
        assertNotNull(openAPI.getInfo());
        assertEquals("TalentAI — Payment Service API", openAPI.getInfo().getTitle());
        assertEquals("1.0.0", openAPI.getInfo().getVersion());
        assertTrue(openAPI.getInfo().getDescription().contains("VietQR"));
        assertTrue(openAPI.getInfo().getDescription().contains("ZaloPay"));

        assertNotNull(openAPI.getServers());
        assertEquals(2, openAPI.getServers().size());
        assertEquals("http://localhost:3008", openAPI.getServers().get(0).getUrl());
        assertEquals("http://localhost:3000", openAPI.getServers().get(1).getUrl());

        assertNotNull(openAPI.getComponents());
        SecurityScheme bearerAuth = openAPI.getComponents().getSecuritySchemes().get("Bearer Authentication");
        assertNotNull(bearerAuth);
        assertEquals(SecurityScheme.Type.HTTP, bearerAuth.getType());
        assertEquals("bearer", bearerAuth.getScheme());
        assertEquals("JWT", bearerAuth.getBearerFormat());

        assertNotNull(openAPI.getTags());
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Order & Payment")));
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Admin Payment & Order Management")));
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Payment Webhooks")));
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Health & Readiness")));
    }
}
