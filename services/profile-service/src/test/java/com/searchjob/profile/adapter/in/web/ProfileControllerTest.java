package com.searchjob.profile.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.adapter.in.web.dto.request.EducationRequest;
import com.searchjob.profile.adapter.in.web.dto.request.ProfileUpdateRequest;
import com.searchjob.profile.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.profile.application.port.in.AddCertificateCommand;
import com.searchjob.profile.application.port.in.CertificateUseCases;
import com.searchjob.profile.application.port.in.EducationUseCases;
import com.searchjob.profile.application.port.in.ExperienceUseCases;
import com.searchjob.profile.application.port.in.ProfileUseCases;
import com.searchjob.profile.application.port.in.SaveEducationCommand;
import com.searchjob.profile.application.port.in.SaveExperienceCommand;
import com.searchjob.profile.application.port.in.UpdateProfileCommand;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.domain.model.Certificate;
import com.searchjob.profile.domain.model.Education;
import com.searchjob.profile.domain.model.Experience;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.Profile;
import com.searchjob.profile.security.ProfilePrincipal;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProfileControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;
    private StubProfileUseCases profileUseCases;
    private StubEducationUseCases educationUseCases;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        profileUseCases = new StubProfileUseCases();
        educationUseCases = new StubEducationUseCases();

        ProfileController controller = new ProfileController(
                profileUseCases,
                educationUseCases,
                new StubExperienceUseCases(),
                new StubCertificateUseCases()
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new PrincipalResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/candidate/profile preserves privacy.isSearchable JSON field and envelope")
    void getProfilePreservesContract() throws Exception {
        mockMvc.perform(get("/api/v1/candidate/profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.userId").value("candidate-1"))
                .andExpect(jsonPath("$.data.privacy.isSearchable").value(true))
                .andExpect(jsonPath("$.data.workPreferences.hybrid").value(false));
    }

    @Test
    @DisplayName("PUT /api/v1/candidate/profile rejects invalid workMode with 400 VALIDATION_FAILED")
    void updateProfileRejectsInvalidWorkMode() throws Exception {
        ProfileUpdateRequest invalid = new ProfileUpdateRequest(
                "Nguyen Van A", null, null, null, null, null, null, null, null, null,
                null, null, null, "VND", null, null, null, null, null, null,
                null, null, null, null, null, null, "INVALID_MODE", null
        );

        mockMvc.perform(put("/api/v1/candidate/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("POST /api/v1/candidate/education returns 201 Created and isStudying JSON field")
    void addEducationPreservesContract() throws Exception {
        EducationRequest request = new EducationRequest(
                "HUST", "BSc", "Computer Science", "GPA 3.8",
                Instant.parse("2020-09-01T00:00:00Z"), null, true);

        mockMvc.perform(post("/api/v1/candidate/education")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.school").value("HUST"))
                .andExpect(jsonPath("$.data.isStudying").value(true));
    }

    @Test
    @DisplayName("DELETE /api/v1/candidate/education/{id} returns 404 PROFILE_NOT_FOUND when missing")
    void deleteMissingEducationReturns404() throws Exception {
        educationUseCases.throwNotFound = true;

        mockMvc.perform(delete("/api/v1/candidate/education/missing-id"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_NOT_FOUND"));
    }

    private static class PrincipalResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.hasParameterAnnotation(AuthenticationPrincipal.class)
                    && ProfilePrincipal.class.isAssignableFrom(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                      NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
            return new ProfilePrincipal("candidate-1",
                    Jwts.claims().add(Map.of("email", "cand@example.com", "displayName", "Candidate One")).build());
        }
    }

    private static class StubProfileUseCases implements ProfileUseCases {
        @Override
        public Profile getOrCreateProfile(CandidateIdentity candidate) {
            return Profile.createNew(candidate, Instant.parse("2026-01-01T00:00:00Z"));
        }

        @Override
        public Profile updateProfile(CandidateIdentity candidate, UpdateProfileCommand command) {
            return getOrCreateProfile(candidate);
        }

        @Override
        public Profile uploadAvatar(CandidateIdentity candidate, FilePayload file) {
            return getOrCreateProfile(candidate);
        }

        @Override
        public Profile deleteAvatar(CandidateIdentity candidate) {
            return getOrCreateProfile(candidate);
        }

        @Override
        public List<String> getSkills(CandidateIdentity candidate) {
            return List.of("Java", "Spring Boot");
        }

        @Override
        public Profile setSkills(CandidateIdentity candidate, List<String> skills) {
            Profile profile = getOrCreateProfile(candidate);
            profile.setSkills(skills);
            return profile;
        }
    }

    private static class StubEducationUseCases implements EducationUseCases {
        boolean throwNotFound;

        @Override
        public List<Education> getEducation(String userId) {
            return List.of();
        }

        @Override
        public Education addEducation(String userId, SaveEducationCommand command) {
            return Education.create(userId, command.school(), command.degree(), command.fieldOfStudy(),
                    command.description(), command.startDate(), command.endDate(), command.isStudying());
        }

        @Override
        public Education updateEducation(String userId, String educationId, SaveEducationCommand command) {
            return addEducation(userId, command);
        }

        @Override
        public void deleteEducation(String userId, String educationId) {
            if (throwNotFound) {
                throw new ResourceNotFoundException("Education not found");
            }
        }
    }

    private static class StubExperienceUseCases implements ExperienceUseCases {
        @Override public List<Experience> getExperience(String userId) { return List.of(); }
        @Override public Experience addExperience(String userId, SaveExperienceCommand command) { return new Experience(); }
        @Override public Experience updateExperience(String userId, String id, SaveExperienceCommand command) { return new Experience(); }
        @Override public void deleteExperience(String userId, String id) {}
    }

    private static class StubCertificateUseCases implements CertificateUseCases {
        @Override public List<Certificate> getCertificates(String userId) { return List.of(); }
        @Override public Certificate addCertificate(String userId, AddCertificateCommand command) { return new Certificate(); }
        @Override public Certificate uploadCertificateAttachment(String userId, String id, FilePayload file) { return new Certificate(); }
        @Override public void deleteCertificateAttachment(String userId, String id) {}
        @Override public void deleteCertificate(String userId, String id) {}
    }
}
