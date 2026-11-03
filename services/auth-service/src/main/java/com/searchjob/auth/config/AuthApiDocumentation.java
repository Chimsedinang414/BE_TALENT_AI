package com.searchjob.auth.config;

import com.searchjob.auth.dto.response.*;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/** Documents the existing Map response envelopes without changing the HTTP contract. */
@Configuration
public class AuthApiDocumentation {
    private static final String PREFIX = "/api/v1/auth/";

    @Bean
    public OpenApiCustomizer authResponseDocumentation() {
        return api -> {
            for (Class<?> model : List.of(AuthResponse.class, TokenResponse.class,
                    UserResponse.class, CheckPermissionResponse.class, ErrorResponse.class)) {
                ModelConverters.getInstance().readAll(model).forEach(api.getComponents()::addSchemas);
            }
            api.getComponents().addSchemas("AuthResult", envelope(ref("AuthResponse")));
            api.getComponents().addSchemas("RefreshResult", envelope(object("tokens", ref("TokenResponse"))));
            api.getComponents().addSchemas("ProfileResult", envelope(object("profile", ref("UserResponse"))));
            api.getComponents().addSchemas("PermissionResult", envelope(ref("CheckPermissionResponse")));
            api.getComponents().addSchemas("MessageResult", message());
            api.getComponents().addSchemas("PasswordResetResult", message().addProperty("resetToken",
                    new StringSchema().description("Chỉ có khi tạo reset token thành công; hiện chưa gửi email.")
                            .example("replace-with-real-reset-token")));
            api.getComponents().addSchemas("DashboardResult", message()
                    .addProperty("userId", new StringSchema().format("uuid"))
                    .addProperty("roles", new ArraySchema().items(object("authority", new StringSchema()
                            .example("ROLE_CANDIDATE"))).description("Chỉ có ở candidate/recruiter-dashboard; gồm role và permission.")));

            api.getPaths().forEach((path, item) -> {
                if (!path.startsWith(PREFIX)) return;
                String endpoint = path.substring(PREFIX.length());
                item.readOperations().forEach(operation -> document(endpoint, operation));
            });
        };
    }

    private void document(String endpoint, Operation operation) {
        boolean publicEndpoint = List.of("register", "login", "social-login", "refresh", "logout",
                "forgot-password", "reset-password").contains(endpoint);
        operation.setSecurity(publicEndpoint ? List.of()
                : List.of(new SecurityRequirement().addList("Bearer Authentication")));
        String schema = switch (endpoint) {
            case "register", "login", "social-login" -> "AuthResult";
            case "refresh" -> "RefreshResult";
            case "me" -> "ProfileResult";
            case "check-permission" -> "PermissionResult";
            case "forgot-password" -> "PasswordResetResult";
            case "candidate-dashboard", "recruiter-dashboard", "admin-dashboard", "create-job-test" -> "DashboardResult";
            default -> "MessageResult";
        };
        operation.getResponses().forEach((status, response) -> {
            if (status.startsWith("2")) {
                Content content = json(ref(schema));
                Map<String, Object> example = successExample(endpoint);
                if (example != null) content.get("application/json").setExample(example);
                response.setContent(content);
            }
        });
        if (operation.getRequestBody() != null) {
            error(operation, "400", "VALIDATION_ERROR", "Request validation failed");
        }
        if (!publicEndpoint) error(operation, "401", "UNAUTHORIZED", "Authentication required");
        error(operation, "500", "INTERNAL_SERVER_ERROR", "An unexpected error occurred");
        switch (endpoint) {
            case "register" -> error(operation, "409", "EMAIL_ALREADY_EXISTS", "Email already exists");
            case "login" -> {
                error(operation, "401", "INVALID_CREDENTIALS", "Invalid email or password");
                disabled(operation);
            }
            case "social-login" -> {
                error(operation, "401", "SOCIAL_AUTH_FAILED", "Invalid social provider token");
                error(operation, "503", "SOCIAL_AUTH_FAILED", "Social provider login is not configured");
                disabled(operation);
            }
            case "refresh" -> {
                error(operation, "401", "REFRESH_TOKEN_INVALID", "Refresh token is invalid or expired");
                disabled(operation);
            }
            case "forgot-password" -> disabled(operation);
            case "change-password", "reset-password" -> {
                error(operation, "400", endpoint.equals("reset-password")
                        ? "PASSWORD_RESET_TOKEN_INVALID" : "INVALID_PASSWORD",
                        endpoint.equals("reset-password") ? "Reset token is invalid, expired or used; or passwords do not match (INVALID_PASSWORD)"
                                : "Current password is incorrect or new passwords do not match");
                disabled(operation);
                if (endpoint.equals("change-password")) notFound(operation);
            }
            case "me", "check-permission" -> notFound(operation);
            case "candidate-dashboard", "recruiter-dashboard", "admin-dashboard", "create-job-test" ->
                    error(operation, "403", "FORBIDDEN", "Insufficient permissions");
            default -> { }
        }
    }

    private Map<String, Object> successExample(String endpoint) {
        String message = switch (endpoint) {
            case "logout" -> "Logged out successfully";
            case "change-password" -> "Password changed successfully. Please log in with your new password.";
            case "reset-password" -> "Password has been reset successfully. Please log in with your new password.";
            case "forgot-password" -> "If an account exists with that email, password reset instructions have been sent.";
            case "candidate-dashboard" -> "Welcome to the Candidate Dashboard";
            case "recruiter-dashboard" -> "Welcome to the Recruiter Dashboard";
            case "admin-dashboard" -> "Welcome to the Admin Dashboard";
            case "create-job-test" -> "Authorized: You have permission to create a job posting!";
            default -> null;
        };
        if (message == null) return null;
        Map<String, Object> example = new java.util.LinkedHashMap<>();
        example.put("success", true);
        example.put("message", message);
        if (endpoint.equals("forgot-password")) example.put("resetToken", "replace-with-real-reset-token");
        if (endpoint.endsWith("-dashboard") || endpoint.equals("create-job-test")) {
            example.put("userId", "123e4567-e89b-12d3-a456-426614174000");
        }
        if (endpoint.equals("candidate-dashboard") || endpoint.equals("recruiter-dashboard")) {
            example.put("roles", List.of(Map.of("authority", endpoint.equals("candidate-dashboard")
                    ? "ROLE_CANDIDATE" : "ROLE_RECRUITER")));
        }
        return example;
    }

    private void disabled(Operation operation) {
        error(operation, "403", "ACCOUNT_DISABLED", "Your account has been disabled");
    }

    private void notFound(Operation operation) {
        error(operation, "404", "RESOURCE_NOT_FOUND", "User not found");
    }

    private void error(Operation operation, String status, String code, String message) {
        ApiResponse response = operation.getResponses().get(status);
        if (response == null) {
            response = new ApiResponse();
            operation.getResponses().addApiResponse(status, response);
        }
        response.setDescription(code + ": " + message
                + (status.equals("400") ? ". Có thể trả VALIDATION_ERROR khi các trường không hợp lệ." : ""));
        Map<String, Object> details = code.equals("VALIDATION_ERROR")
                ? Map.of("details", Map.of("email", "Invalid email address format")) : Map.of();
        java.util.Map<String, Object> error = new java.util.LinkedHashMap<>(details);
        error.put("code", code);
        error.put("message", message);
        error.put("timestamp", "2026-11-02T03:00:00Z");
        response.setContent(new Content().addMediaType("application/json", new MediaType()
                .schema(ref("ErrorResponse")).example(Map.of("error", error))));
    }

    private static Content json(Schema<?> schema) {
        return new Content().addMediaType("application/json", new MediaType().schema(schema));
    }

    private static Schema<?> ref(String name) {
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    private static ObjectSchema object(String name, Schema<?> value) {
        ObjectSchema schema = new ObjectSchema();
        schema.addProperty(name, value);
        schema.addRequiredItem(name);
        return schema;
    }

    private static ObjectSchema envelope(Schema<?> data) {
        ObjectSchema schema = object("success", new BooleanSchema().example(true));
        schema.addProperty("data", data);
        schema.addRequiredItem("data");
        return schema;
    }

    private static ObjectSchema message() {
        ObjectSchema schema = object("success", new BooleanSchema().example(true));
        schema.addProperty("message", new StringSchema().description("Thông báo kết quả thao tác.")
                .example("Logged out successfully"));
        schema.addRequiredItem("message");
        return schema;
    }
}
