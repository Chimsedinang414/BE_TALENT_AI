package com.searchjob.auth.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OpenApiCustomizer;

import java.util.Map;

@SuppressWarnings({"rawtypes", "unchecked"})
class AuthApiDocumentationTest {

    @Test
    @DisplayName("should customize OpenAPI with real envelopes, schemas and security requirements")
    void anonymousDocumentationContainsRealEnvelopesExamplesAndEndpointSecurity() {
        AuthApiDocumentation documentation = new AuthApiDocumentation();
        OpenApiCustomizer customizer = documentation.authResponseDocumentation();

        OpenAPI api = new OpenAPI();
        api.setComponents(new Components());
        Paths paths = new Paths();

        // 1. /api/v1/auth/register (POST)
        Operation registerOp = new Operation().responses(new ApiResponses());
        registerOp.setRequestBody(new RequestBody());
        registerOp.getResponses().addApiResponse("201", new io.swagger.v3.oas.models.responses.ApiResponse());
        paths.addPathItem("/api/v1/auth/register", new PathItem().post(registerOp));

        // 2. /api/v1/auth/login (POST)
        Operation loginOp = new Operation().responses(new ApiResponses());
        loginOp.setRequestBody(new RequestBody());
        loginOp.getResponses().addApiResponse("200", new io.swagger.v3.oas.models.responses.ApiResponse());
        paths.addPathItem("/api/v1/auth/login", new PathItem().post(loginOp));

        // 3. /api/v1/auth/me (GET)
        Operation meOp = new Operation().responses(new ApiResponses());
        meOp.getResponses().addApiResponse("200", new io.swagger.v3.oas.models.responses.ApiResponse());
        paths.addPathItem("/api/v1/auth/me", new PathItem().get(meOp));

        api.setPaths(paths);

        // Execute customizer
        customizer.customise(api);

        // Verify security requirements
        org.assertj.core.api.Assertions.assertThat(registerOp.getSecurity()).isEmpty();
        org.assertj.core.api.Assertions.assertThat(loginOp.getSecurity()).isEmpty();
        org.assertj.core.api.Assertions.assertThat(meOp.getSecurity()).isNotEmpty();
        org.assertj.core.api.Assertions.assertThat(meOp.getSecurity().get(0)).containsKey("Bearer Authentication");

        // Verify response schema $ref
        org.assertj.core.api.Assertions.assertThat(registerOp.getResponses().get("201").getContent().get("application/json").getSchema().get$ref())
                .isEqualTo("#/components/schemas/AuthResult");

        // Verify components schemas
        Map<String, Schema> schemas = api.getComponents().getSchemas();
        org.assertj.core.api.Assertions.assertThat(schemas).containsKey("AuthResult");
        org.assertj.core.api.Assertions.assertThat(schemas).containsKey("RefreshResult");
        org.assertj.core.api.Assertions.assertThat(schemas).containsKey("ProfileResult");
        org.assertj.core.api.Assertions.assertThat(schemas).containsKey("PermissionResult");
        org.assertj.core.api.Assertions.assertThat(schemas).containsKey("PasswordResetResult");
        org.assertj.core.api.Assertions.assertThat(schemas).containsKey("DashboardResult");

        Schema authResult = schemas.get("AuthResult");
        Schema authData = (Schema) authResult.getProperties().get("data");
        org.assertj.core.api.Assertions.assertThat(authData.get$ref()).isEqualTo("#/components/schemas/AuthResponse");

        Schema refreshResult = schemas.get("RefreshResult");
        Schema refreshData = (Schema) refreshResult.getProperties().get("data");
        org.assertj.core.api.Assertions.assertThat(refreshData.getProperties()).containsKey("tokens");

        Schema profileResult = schemas.get("ProfileResult");
        Schema profileData = (Schema) profileResult.getProperties().get("data");
        org.assertj.core.api.Assertions.assertThat(profileData.getProperties()).containsKey("profile");

        // Verify Error response for login 403
        org.assertj.core.api.Assertions.assertThat(loginOp.getResponses()).containsKey("403");
        Map errorExample = (Map) loginOp.getResponses().get("403").getContent()
                .get("application/json").getExample();
        org.assertj.core.api.Assertions.assertThat(errorExample).containsKey("error");
        Map errorMap = (Map) errorExample.get("error");
        org.assertj.core.api.Assertions.assertThat(errorMap.get("code")).isEqualTo("ACCOUNT_DISABLED");
    }
}
