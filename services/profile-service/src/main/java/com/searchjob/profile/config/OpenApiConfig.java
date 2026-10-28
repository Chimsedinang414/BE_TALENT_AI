package com.searchjob.profile.config;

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
 * Cấu hình OpenAPI/Swagger cho profile-service.
 *
 * <p>Swagger UI: {@code http://localhost:{port}/swagger-ui/index.html}</p>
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
    public OpenAPI profileServiceOpenApi(@Value("${server.port:3002}") int port) {
        return new OpenAPI()
            .info(new Info()
                .title("TalentAI — Profile Service API")
                .description(
                    "Microservice quản lý hồ sơ ứng viên (Candidate Profile), kỹ năng (Skills), "
                    + "học vấn (Education), kinh nghiệm làm việc (Experience), chứng chỉ (Certificates), "
                    + "và tải lên/quản lý CV (Resumes) với kho lưu trữ đối tượng S3/MinIO cho nền tảng TalentAI."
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
                    .description("Local Development")
            ))
            .tags(List.of(
                new Tag().name("Candidate Profile").description("Quản lý thông tin tổng quan hồ sơ ứng viên"),
                new Tag().name("Candidate Skills").description("Quản lý danh sách kỹ năng chuyên môn"),
                new Tag().name("Candidate Education").description("Quản lý quá trình học vấn và bằng cấp"),
                new Tag().name("Candidate Experience").description("Quản lý kinh nghiệm và lịch sử làm việc"),
                new Tag().name("Candidate Certificates").description("Quản lý chứng chỉ nghề nghiệp"),
                new Tag().name("Candidate Resumes (CVs)").description("Tải lên, quản lý phiên bản và đặt CV mặc định"),
                new Tag().name("Health & Diagnostics").description("Kiểm tra sức khỏe và độ sẵn sàng của service")
            ))
            .components(new Components()
                .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                    .name(SECURITY_SCHEME_NAME)
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")
                    .description("Nhập JWT Access Token (nhận từ Auth Service hoặc test token có role CANDIDATE)")
                )
            )
            .addSecurityItem(new SecurityRequirement()
                .addList(SECURITY_SCHEME_NAME)
            );
    }
}
