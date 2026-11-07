package com.searchjob.notification.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Cấu hình OpenAPI/Swagger cho notification-service.
 *
 * <p>Swagger UI: {@code http://localhost:{port}/swagger-ui.html} hoặc {@code /swagger-ui/index.html}</p>
 * <p>OpenAPI JSON: {@code http://localhost:{port}/v3/api-docs}</p>
 *
 * <p>Sử dụng JWT Bearer token scheme — người dùng có thể nhấn nút "Authorize"
 * trên Swagger UI để dán Access Token, sau đó mọi request sẽ tự gắn header
 * {@code Authorization: Bearer <token>}.</p>
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    @Bean
    public OpenAPI notificationServiceOpenApi(@Value("${server.port:3007}") int port) {
        return new OpenAPI()
                .info(new Info()
                        .title("TalentAI — Notification Service API")
                        .description(
                                "Microservice quản lý và điều hướng thông báo (In-app Notifications & Email Dispatcher) "
                                        + "cho Ứng viên (Candidate), Nhà tuyển dụng (Recruiter) và toàn bộ hệ thống TalentAI Platform."
                        )
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("TalentAI Backend Team")
                                .email("backend@talentai.dev")
                        )
                        .license(new License()
                                .name("Private")
                                .url("https://talentai.dev")
                        )
                )
                .servers(List.of(
                        new Server()
                                .url("http://localhost:" + port)
                                .description("Direct Service Access (Port " + port + ")"),
                        new Server()
                                .url("http://localhost:3000")
                                .description("Via API Gateway (Port 3000)")
                ))
                .tags(List.of(
                        new Tag().name("Notifications").description("Quản lý thông báo in-app, đánh dấu đã đọc và thống kê chưa đọc"),
                        new Tag().name("Health Check").description("Kiểm tra tình trạng liveness và readiness của service")
                ))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Nhập JWT Access Token (hỗ trợ cả CANDIDATE, RECRUITER, ADMIN)")
                        )
                )
                .addSecurityItem(new SecurityRequirement()
                        .addList(SECURITY_SCHEME_NAME)
                );
    }
}

