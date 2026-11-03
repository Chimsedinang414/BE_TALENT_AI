package com.searchjob.auth.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Cấu hình OpenAPI/Swagger cho auth-service.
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
    public OpenAPI authServiceOpenApi(@Value("${server.port:3001}") int port) {
        return new OpenAPI()
            .info(new Info()
                .title("TalentAI — Auth Service API")
                .description(
                    "Microservice quản lý xác thực và phân quyền (Authentication & Authorization) "
                    + "cho nền tảng TalentAI. Bao gồm đăng ký, đăng nhập, quản lý token JWT, "
                    + "đổi/reset mật khẩu, đăng nhập mạng xã hội, và kiểm tra quyền RBAC. "
                    + "Cách thử: register hoặc login → sao chép data.tokens.accessToken → Authorize "
                    + "(dán riêng token, không thêm Bearer) → gọi /api/v1/auth/me. "
                    + "Refresh/logout nhận refreshToken trong body. Các token ví dụ chỉ minh họa, cần thay bằng token thật."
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
            .components(new Components()
                .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                    .name(SECURITY_SCHEME_NAME)
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")
                    .description("Nhập Access Token nhận được từ API Login hoặc Register")
                )
            );
    }
}
