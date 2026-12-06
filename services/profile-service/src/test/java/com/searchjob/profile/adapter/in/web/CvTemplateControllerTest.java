package com.searchjob.profile.adapter.in.web;

import com.searchjob.profile.adapter.in.web.exception.CvExceptionHandler;
import com.searchjob.profile.adapter.in.web.mapper.CvWebMapper;
import com.searchjob.profile.application.port.in.CvTemplateUseCases;
import com.searchjob.profile.config.ProfileUseCaseConfig;
import com.searchjob.profile.domain.model.cv.CvDesign;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import com.searchjob.profile.security.JwtAuthenticationFilter;
import com.searchjob.profile.security.JwtClaimsVerifier;
import com.searchjob.profile.security.SecurityConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = CvTemplateController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProfileUseCaseConfig.class)
)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, CvWebMapper.class, CvExceptionHandler.class})
@ActiveProfiles("test")
class CvTemplateControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CvTemplateUseCases cvTemplateUseCases;

    @MockitoBean
    private JwtClaimsVerifier jwtClaimsVerifier;

    @Test
    @DisplayName("GET /api/v1/cv-templates returns 200 with catalog schemaVersion and items for ROLE_CANDIDATE")
    void listTemplatesReturnsCatalogForCandidate() throws Exception {
        mockToken("Bearer cand-token", "candidate-1", List.of("CANDIDATE"));
        CvTemplateCatalog catalog = new CvTemplateCatalog(
                1,
                List.of(new CvTemplateItem(
                        "modern-1",
                        "Modern Classic",
                        "templates/modern-1.png",
                        List.of("vi", "en"),
                        new CvDesign("Inter", 14, 1.5, "#2563EB", 16)
                ))
        );
        when(cvTemplateUseCases.listTemplates()).thenReturn(catalog);

        mockMvc.perform(get("/api/v1/cv-templates")
                        .header("Authorization", "Bearer cand-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.schemaVersion").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value("modern-1"))
                .andExpect(jsonPath("$.data.items[0].name").value("Modern Classic"))
                .andExpect(jsonPath("$.data.items[0].previewAssetKey").value("templates/modern-1.png"))
                .andExpect(jsonPath("$.data.items[0].supportedLocales[0]").value("vi"))
                .andExpect(jsonPath("$.data.items[0].supportedLocales[1]").value("en"))
                .andExpect(jsonPath("$.data.items[0].defaultDesign.fontFamily").value("Inter"))
                .andExpect(jsonPath("$.data.items[0].defaultDesign.fontSizePx").value(14))
                .andExpect(jsonPath("$.data.items[0].defaultDesign.accentColor").value("#2563EB"));
    }

    @Test
    @DisplayName("GET /api/v1/cv-templates returns 401 UNAUTHORIZED without bearer token")
    void listTemplatesRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/cv-templates"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("GET /api/v1/cv-templates returns 403 FORBIDDEN for ROLE_RECRUITER")
    void listTemplatesRejectsRecruiterRole() throws Exception {
        mockToken("Bearer recruiter-token", "recruiter-1", List.of("RECRUITER"));

        mockMvc.perform(get("/api/v1/cv-templates")
                        .header("Authorization", "Bearer recruiter-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    private void mockToken(String bearerHeader, String userId, List<String> roles) {
        Claims claims = Jwts.claims()
                .subject(userId)
                .add("roles", roles)
                .build();
        when(jwtClaimsVerifier.verify(bearerHeader)).thenReturn(claims);
    }
}
