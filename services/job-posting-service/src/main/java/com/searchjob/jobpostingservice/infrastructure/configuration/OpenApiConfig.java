package com.searchjob.jobpostingservice.infrastructure.configuration;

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
 * Cấu hình OpenAPI/Swagger UI cho job-posting-service.
 *
 * <p>Swagger UI: {@code http://localhost:{port}/swagger-ui.html} hoặc {@code http://localhost:{port}/swagger-ui/index.html}</p>
 * <p>OpenAPI Spec JSON: {@code http://localhost:{port}/v3/api-docs}</p>
 *
 * <p>Hỗ trợ Bearer Authentication: Bấm nút "Authorize" trên giao diện Swagger UI
 * để dán JWT Access Token (nhận từ auth-service) cho các endpoint yêu cầu quyền CANDIDATE hoặc RECRUITER.</p>
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    @Bean
    public OpenAPI jobPostingServiceOpenApi(@Value("${server.port:3004}") int port) {
        return new OpenAPI()
                .info(new Info()
                        .title("TalentAI — Job Posting Service API")
                        .description(
                                "Microservice quản lý tin tuyển dụng (Job Postings), tìm kiếm việc làm tối ưu SLA < 200ms, "
                                + "quản lý vòng đời tin (Draft, Active, Paused, Closed, Expired), danh mục nghề nghiệp và kỹ năng, "
                                + "cùng tính năng lưu việc làm (Saved Jobs) dành cho ứng viên trên nền tảng TalentAI."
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
                        new Tag().name("Public Job Postings").description("Tìm kiếm, lọc theo nhiều tiêu chí và xem chi tiết tin tuyển dụng công khai"),
                        new Tag().name("Recruiter Job Postings").description("Tạo mới, chỉnh sửa, xuất bản, tạm dừng hoặc đóng tin tuyển dụng dành cho Recruiter"),
                        new Tag().name("Candidate Saved Jobs").description("Lưu, xem danh sách và xóa việc làm đã lưu dành cho Candidate"),
                        new Tag().name("Job Catalog & Skills").description("Tra cứu danh mục ngành nghề, địa điểm làm việc và quản lý kỹ năng chuyên môn"),
                        new Tag().name("Admin Job Categories").description("Quản trị danh mục vị trí công việc gắn với ngành nghề (Admin)"),
                        new Tag().name("Health & Readiness").description("Endpoints kiểm tra sức khỏe và độ sẵn sàng của service")
                ))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Dán JWT Access Token (với role ROLE_CANDIDATE hoặc ROLE_RECRUITER)")
                        )
                )
                .addSecurityItem(new SecurityRequirement()
                        .addList(SECURITY_SCHEME_NAME)
                );
    }
}

