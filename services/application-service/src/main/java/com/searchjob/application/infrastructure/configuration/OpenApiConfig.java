package com.searchjob.application.infrastructure.configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springdoc.core.customizers.OpenApiCustomizer;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenApiCustomizer applicationSnapshotSchema() {
        // Keep transport documentation outside the framework-independent result model.
        return api -> {
            if (api.getComponents() == null || api.getComponents().getSchemas() == null) return;
            Schema<?> view = api.getComponents().getSchemas().get("ApplicationView");
            if (view == null || view.getProperties() == null) return;
            var snapshot = view.getProperties().get("applicantSnapshot");
            if (snapshot != null) snapshot.setDescription("Candidate data captured at submission, including avatarUrl, educations, experiences and certificates. Older applications return null avatarUrl and empty arrays for uncaptured sections; current profile data is never substituted.");
        };
    }

    @Bean
    OpenAPI applicationOpenApi() {
        return new OpenAPI()
                .info(new Info().title("TalentAI - Application Service API").version("1.0.0")
                        .description("Candidate applications and recruiter application management. Use an Auth access token with the required role and permissions."))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
