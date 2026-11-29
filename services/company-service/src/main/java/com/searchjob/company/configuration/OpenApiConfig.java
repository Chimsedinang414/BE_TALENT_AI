package com.searchjob.company.configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình OpenAPI/Swagger UI cho company-service.
 *
 * <p>Swagger UI: {@code http://localhost:{port}/swagger-ui.html} hoặc {@code http://localhost:{port}/swagger-ui/index.html}</p>
 * <p>OpenAPI Spec JSON: {@code http://localhost:{port}/v3/api-docs}</p>
 *
 * <p>Hỗ trợ Bearer Authentication: Bấm nút "Authorize" trên giao diện Swagger UI
 * để dán JWT Access Token (nhận từ auth-service) cho các endpoint yêu cầu quyền RECRUITER hoặc ADMIN.</p>
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    @Bean
    public OpenAPI companyServiceOpenApi(@Value("${server.port:3003}") int port) {
        return new OpenAPI()
                .info(new Info()
                        .title("TalentAI — Company Service API")
                        .description(
                                "Microservice quản lý hồ sơ doanh nghiệp (Company Profile), "
                                + "quy trình xác minh doanh nghiệp (Verification), danh mục ngành nghề (Industries), "
                                + "và địa điểm (Locations) trên nền tảng tuyển dụng TalentAI."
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
                        new Tag().name("Recruiter Company").description("Quản lý hồ sơ công ty và gửi yêu cầu xác minh dành cho Recruiter"),
                        new Tag().name("Public Companies").description("Tìm kiếm và tra cứu chi tiết công ty công khai"),
                        new Tag().name("Admin Company Management").description("Kiểm duyệt và quản lý trạng thái xác thực doanh nghiệp dành cho Admin"),
                        new Tag().name("Master Data").description("Danh mục ngành nghề (Industries) và địa điểm (Locations)"),
                        new Tag().name("Health & Readiness").description("Endpoints kiểm tra sức khỏe và độ sẵn sàng của service")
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
