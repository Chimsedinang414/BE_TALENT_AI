package com.searchjob.profile.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.adapter.in.web.dto.request.UpdateCvRequest;
import com.searchjob.profile.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.profile.application.port.in.ResumeUseCases;
import com.searchjob.profile.application.port.in.UpdateResumeMetadataCommand;
import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.exception.MediaStorageException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import com.searchjob.profile.domain.model.Resume;
import com.searchjob.profile.security.ProfilePrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.time.Instant;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ResumeControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;
    private StubResumeUseCases resumeUseCases;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        resumeUseCases = new StubResumeUseCases();

        ResumeController controller = new ResumeController(resumeUseCases);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new PrincipalResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/cvs returns 201 Created and serializes isDefault JSON key")
    void uploadResumeReturnsCreatedAndIsDefaultField() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "backend_cv.pdf", "application/pdf", "%PDF-1.7 sample".getBytes());

        mockMvc.perform(multipart("/api/v1/cvs").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.isDefault").value(true))
                .andExpect(jsonPath("$.data.fileName").value("backend_cv.pdf"));
    }

    @Test
    @DisplayName("POST /api/v1/cvs maps storage gateway exception to 502 INTERNAL_SERVER_ERROR")
    void uploadResumeMapsGatewayFailureTo502() throws Exception {
        resumeUseCases.throwGatewayFailure = true;
        MockMultipartFile file = new MockMultipartFile(
                "file", "backend_cv.pdf", "application/pdf", "%PDF-1.7 sample".getBytes());

        mockMvc.perform(multipart("/api/v1/cvs").file(file))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_SERVER_ERROR"));
    }

    @Test
    @DisplayName("GET /api/v1/cvs/{id} returns 404 for ROLE_RECRUITER without ownership")
    void getResumeRejectsRecruiterRole() throws Exception {
        var recruiterAuth = new UsernamePasswordAuthenticationToken(
                "recruiter-1", null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(get("/api/v1/cvs/cv-123").principal(recruiterAuth))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /api/v1/cvs/{id} returns the CV for its owner")
    void getResumeAllowsOwner() throws Exception {
        var ownerAuth = new UsernamePasswordAuthenticationToken(
                new ProfilePrincipal("candidate-1", null), null,
                List.of(new SimpleGrantedAuthority("ROLE_CANDIDATE")));

        mockMvc.perform(get("/api/v1/cvs/cv-123").principal(ownerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("cv-123"))
                .andExpect(jsonPath("$.data.cvTitle").value("Candidate CV"));
    }

    @Test
    @DisplayName("PUT /api/v1/cvs/{id} maps domain validation error to 400 VALIDATION_FAILED")
    void updateResumeMapsValidationFailureTo400() throws Exception {
        resumeUseCases.throwValidation = true;
        UpdateCvRequest req = new UpdateCvRequest("New Title", true);

        mockMvc.perform(put("/api/v1/cvs/cv-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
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
            return new ProfilePrincipal("candidate-1", null);
        }
    }

    private static class StubResumeUseCases implements ResumeUseCases {
        boolean throwGatewayFailure;
        boolean throwValidation;

        @Override
        public List<Resume> listResumes(String userId) {
            return List.of();
        }

        @Override
        public List<Resume> listResumeVersions(String userId, String cvId) {
            return List.of();
        }

        @Override
        public Resume getCandidateResume(String userId, String id) {
            Resume r = new Resume();
            r.setId(id);
            r.setUserId(userId);
            r.setCvTitle("Candidate CV");
            return r;
        }

        @Override
        public Resume getResumeForRecruiter(String id) {
            Resume r = new Resume();
            r.setId(id);
            r.setUserId("candidate-1");
            r.setCvTitle("Recruiter View CV");
            return r;
        }

        @Override
        public Resume uploadResume(String userId, FilePayload file, String cvId) {
            if (throwGatewayFailure) {
                throw new MediaStorageException("Unable to upload resume to Cloudinary", true);
            }
            return Resume.createUploaded(
                    userId,
                    "cv-root-1",
                    1,
                    new MediaUploadResult("pub-1", "http://cv.pdf", "https://cv.pdf",
                            "pdf", "raw", file.sizeBytes(), null, null, Instant.now()),
                    file.originalFilename(),
                    "application/pdf",
                    file.sizeBytes(),
                    true,
                    Instant.now()
            );
        }

        @Override
        public Resume updateResumeMetadata(String userId, String id, UpdateResumeMetadataCommand command) {
            if (throwValidation) {
                throw new InvalidProfileInputException("Invalid resume update");
            }
            Resume r = getCandidateResume(userId, id);
            r.setDefault(Boolean.TRUE.equals(command.isDefault()));
            return r;
        }

        @Override
        public Resume replaceResumeFile(String userId, String id, FilePayload file, String title) {
            return getCandidateResume(userId, id);
        }

        @Override
        public void setDefaultResume(String userId, String id) {
        }

        @Override
        public void deleteResume(String userId, String id) {
        }
    }
}
