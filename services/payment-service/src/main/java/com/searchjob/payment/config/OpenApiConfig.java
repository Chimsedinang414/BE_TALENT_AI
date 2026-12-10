package com.searchjob.payment.config;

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
 * Cấu hình OpenAPI/Swagger UI cho payment-service.
 *
 * <p>Swagger UI: {@code http://localhost:{port}/swagger-ui.html} hoặc {@code http://localhost:{port}/swagger-ui/index.html}</p>
 * <p>OpenAPI Spec JSON: {@code http://localhost:{port}/v3/api-docs}</p>
 *
 * <p>Hỗ trợ Bearer Authentication: Bấm nút "Authorize" trên giao diện Swagger UI
 * để dán JWT Access Token (nhận từ auth-service) cho các endpoint yêu cầu quyền RECRUITER/ADMIN.</p>
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    @Bean
    public OpenAPI paymentServiceOpenApi(@Value("${server.port:3008}") int port) {
        return new OpenAPI()
                .info(new Info()
                        .title("TalentAI — Payment Service API")
                        .description(
                                "Microservice xử lý thanh toán (Payment Service) cho nền tảng tuyển dụng TalentAI. "
                                + "Bao gồm: Tạo đơn hàng đa cổng (VNPay, MoMo, ZaloPay), tra cứu trạng thái đơn hàng & giao dịch, "
                                + "tiếp nhận webhook/IPN callback có xác thực chữ ký (HMAC-SHA512 / HMAC-SHA256), "
                                + "API hoàn tiền cho Admin (tự động qua VNPay/MoMo/ZaloPay và xác nhận thủ công khi cần), "
                                + "cùng cơ chế Transactional Outbox và Saga Compensation khi kích hoạt gói dịch vụ thất bại."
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
                        new Tag().name("Order & Payment").description("Endpoints quản lý đơn hàng, hỗ trợ VNPay, MoMo và ZaloPay"),
                        new Tag().name("Admin Payment & Order Management").description("Endpoints dành cho Admin quản trị đơn hàng, hoàn tiền và thống kê doanh thu"),
                        new Tag().name("Payment Webhooks").description("Endpoints tiếp nhận callback bất đồng bộ từ các cổng thanh toán"),
                        new Tag().name("Health & Readiness").description("Endpoints kiểm tra trạng thái hoạt động của payment-service")
                ))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Dán JWT Access Token với quyền ROLE_RECRUITER hoặc ROLE_ADMIN")
                        )
                )
                .addSecurityItem(new SecurityRequirement()
                        .addList(SECURITY_SCHEME_NAME)
                );
    }
}
