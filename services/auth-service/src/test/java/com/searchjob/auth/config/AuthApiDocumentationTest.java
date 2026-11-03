package com.searchjob.auth.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.auth.controller.AuthController;
import com.searchjob.auth.security.SecurityConfig;
import com.searchjob.auth.security.jwt.JwtAuthenticationEntryPoint;
import com.searchjob.auth.security.jwt.JwtAuthenticationFilter;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import com.searchjob.auth.security.userdetails.UserDetailsServiceImpl;
import com.searchjob.auth.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = AuthApiDocumentationTest.DocumentationApplication.class)
@AutoConfigureMockMvc
class AuthApiDocumentationTest {
    @Configuration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({AuthController.class, SecurityConfig.class, JwtAuthenticationFilter.class,
            JwtAuthenticationEntryPoint.class, JwtTokenProvider.class,
            OpenApiConfig.class, AuthApiDocumentation.class})
    static class DocumentationApplication { }

    @MockitoBean AuthService authService;
    @MockitoBean PasswordService passwordService;
    @MockitoBean SocialAuthService socialAuthService;
    @MockitoBean RbacService rbacService;
    @MockitoBean UserDetailsServiceImpl userDetailsService;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    void anonymousDocumentationContainsRealEnvelopesExamplesAndEndpointSecurity() throws Exception {
        String json = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode api = mapper.readTree(json);
        JsonNode paths = api.path("paths");
        assertThat(paths.path("/api/v1/auth/register").path("post").path("security").size()).isZero();
        assertThat(paths.path("/api/v1/auth/login").path("post").path("security").size()).isZero();
        assertThat(paths.path("/api/v1/auth/me").path("get").path("security")
                .get(0).has("Bearer Authentication")).isTrue();
        assertThat(paths.path("/api/v1/auth/register").path("post").path("responses").path("201")
                .path("content").path("application/json").path("schema").path("$ref").asText())
                .isEqualTo("#/components/schemas/AuthResult");
        JsonNode schemas = api.path("components").path("schemas");
        assertThat(schemas.path("AuthResult").path("properties").path("data").path("$ref").asText())
                .isEqualTo("#/components/schemas/AuthResponse");
        assertThat(schemas.path("RefreshResult").path("properties").path("data")
                .path("properties").has("tokens")).isTrue();
        assertThat(schemas.path("ProfileResult").path("properties").path("data")
                .path("properties").has("profile")).isTrue();
        assertThat(schemas.path("RegisterRequest").path("properties").path("email").path("example").asText())
                .isEqualTo("candidate@example.com");
        assertThat(paths.path("/api/v1/auth/login").path("post").path("responses").path("403")
                .path("content").path("application/json").path("example")
                .path("error").path("code").asText()).isEqualTo("ACCOUNT_DISABLED");
    }

    @Test
    void swaggerConfigurationIsPublicButUserEndpointStillRequiresAuthentication() throws Exception {
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }
}
