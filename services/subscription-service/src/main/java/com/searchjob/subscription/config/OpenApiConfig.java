package com.searchjob.subscription.config;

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

@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    @Bean
    public OpenAPI subscriptionServiceOpenApi(@Value("${server.port:3009}") int port) {
        return new OpenAPI()
                .info(new Info()
                        .title("TalentAI — Subscription Service API")
                        .description(
                                "Microservice quản lý gói cước, quyền lợi dịch vụ và hạn mức sử dụng (Quotas) "
                                + "dành cho nhà tuyển dụng trên nền tảng TalentAI. "
                                + "Tự động kích hoạt gói khi tiêu thụ event payment.completed từ Kafka (kèm DLQ & Saga Compensation "
                                + "subscription.activation_failed khi lỗi), và cung cấp API nội bộ cho job-posting-service kiểm tra hạn mức."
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
                                .description("Local Development"),
                        new Server()
                                .url("http://localhost:3000")
                                .description("API Gateway Routing")
                ))
                .tags(List.of(
                        new Tag().name("Plans").description("Tra cứu danh mục gói dịch vụ và đơn giá chính thức"),
                        new Tag().name("Subscriptions").description("Quản lý gói thuê bao và hạn mức còn lại của nhà tuyển dụng"),
                        new Tag().name("Internal Quotas").description("Endpoints nội bộ giữa các microservices để kiểm tra và trừ hạn mức"),
                        new Tag().name("Health & Readiness").description("Endpoints kiểm tra trạng thái hoạt động của subscription-service")
                ))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Dán JWT Access Token với role ROLE_RECRUITER hoặc ROLE_ADMIN")
                        )
                )
                .addSecurityItem(new SecurityRequirement()
                        .addList(SECURITY_SCHEME_NAME)
                );
    }
}

