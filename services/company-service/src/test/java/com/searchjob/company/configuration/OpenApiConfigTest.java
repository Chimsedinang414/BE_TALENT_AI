package com.searchjob.company.configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OpenApiConfigTest {

    @Test
    @DisplayName("should configure OpenAPI with correct metadata, security scheme, and tags")
    void shouldConfigureOpenApiProperly() {
        OpenApiConfig config = new OpenApiConfig();
        OpenAPI openAPI = config.companyServiceOpenApi(3003);

        assertNotNull(openAPI);
        assertNotNull(openAPI.getInfo());
        assertEquals("TalentAI — Company Service API", openAPI.getInfo().getTitle());
        assertEquals("1.0.0", openAPI.getInfo().getVersion());
        assertTrue(openAPI.getInfo().getDescription().contains("Company Profile"));

        // Verify servers
        assertNotNull(openAPI.getServers());
        assertEquals(2, openAPI.getServers().size());
        assertEquals("http://localhost:3003", openAPI.getServers().get(0).getUrl());
        assertEquals("http://localhost:3000", openAPI.getServers().get(1).getUrl());

        // Verify Security Scheme
        assertNotNull(openAPI.getComponents());
        assertNotNull(openAPI.getComponents().getSecuritySchemes());
        SecurityScheme bearerAuth = openAPI.getComponents().getSecuritySchemes().get("Bearer Authentication");
        assertNotNull(bearerAuth);
        assertEquals(SecurityScheme.Type.HTTP, bearerAuth.getType());
        assertEquals("bearer", bearerAuth.getScheme());
        assertEquals("JWT", bearerAuth.getBearerFormat());

        // Verify tags
        assertNotNull(openAPI.getTags());
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Recruiter Company")));
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Public Companies")));
        assertTrue(openAPI.getTags().stream().anyMatch(t -> t.getName().equals("Admin Company Management")));
    }
}

