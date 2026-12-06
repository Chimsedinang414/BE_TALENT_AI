package com.searchjob.profile.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.adapter.in.web.exception.CvExceptionHandler;
import com.searchjob.profile.adapter.in.web.mapper.CvWebMapper;
import com.searchjob.profile.application.port.in.CvDocumentUseCases;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromContentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromTemplateCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvCreateResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvDocumentResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.DeleteCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.DuplicateCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.UpdateCvDocumentCommand;
import com.searchjob.profile.config.ProfileUseCaseConfig;
import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.exception.CvDocumentNotFoundException;
import com.searchjob.profile.domain.exception.CvRequestKeyReusedException;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.exception.CvTemplateImmutableException;
import com.searchjob.profile.domain.exception.CvVersionConflictException;
import com.searchjob.profile.domain.model.cv.CvAsset;
import com.searchjob.profile.domain.model.cv.CvCreationInfo;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvOperationType;
import com.searchjob.profile.domain.model.cv.CvPage;
import com.searchjob.profile.security.JwtAuthenticationFilter;
import com.searchjob.profile.security.JwtClaimsVerifier;
import com.searchjob.profile.security.SecurityConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = CvDocumentController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProfileUseCaseConfig.class)
)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, CvWebMapper.class, CvExceptionHandler.class})
@ActiveProfiles("test")
class CvDocumentControllerTest {

    private static final String AUTH_CANDIDATE = "Bearer candidate-token";
    private static final String AUTH_RECRUITER = "Bearer recruiter-token";
    private static final String OWNER_ID = "candidate-1";
    private static final String DOC_ID = "doc-111";
    private static final String ASSET_ID = "asset-222";
    private static final String REQUEST_UUID = "550e8400-e29b-41d4-a716-446655440000";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CvDocumentUseCases cvDocumentUseCases;

    @MockitoBean
    private JwtClaimsVerifier jwtClaimsVerifier;

    @BeforeEach
    void setUpTokens() {
        mockToken(AUTH_CANDIDATE, OWNER_ID, List.of("CANDIDATE"));
        mockToken(AUTH_RECRUITER, "recruiter-1", List.of("RECRUITER"));
    }

    @Test
    @DisplayName("POST /api/v1/cv-documents creates from template (201) and replays idempotently (200) without internal fields")
    void createFromTemplateReturns201AndReplayReturns200() throws Exception {
        CvDocument doc = sampleDocument(1);
        CvAsset asset = sampleAsset();
        when(cvDocumentUseCases.createFromTemplate(any(CreateFromTemplateCommand.class)))
                .thenReturn(new CvCreateResult(doc, List.of(asset), false))
                .thenReturn(new CvCreateResult(doc, List.of(asset), true));

        String body = objectMapper.writeValueAsString(Map.of(
                "clientRequestId", REQUEST_UUID,
                "title", "  My Backend CV  ",
                "source", Map.of(
                        "kind", "template",
                        "templateId", "modern-1",
                        "locale", "en"
                )
        ));

        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(DOC_ID))
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.schemaVersion").value(1))
                .andExpect(jsonPath("$.data.title").value("My Backend CV"))
                .andExpect(jsonPath("$.data.content.type").value("doc"))
                .andExpect(jsonPath("$.data.assets[0].id").value(ASSET_ID))
                .andExpect(jsonPath("$.data.assets[0].url").value("/api/v1/cv-documents/" + DOC_ID + "/media/" + ASSET_ID))
                .andExpect(jsonPath("$.data.createdAt").value("2026-10-20T21:05:00Z"))
                .andExpect(jsonPath("$.data.updatedAt").value("2026-10-20T21:06:00Z"))
                .andExpect(jsonPath("$.data.ownerId").doesNotExist())
                .andExpect(jsonPath("$.data.creation").doesNotExist())
                .andExpect(jsonPath("$.data.deletedAt").doesNotExist())
                .andExpect(jsonPath("$.data.assets[0].storageKey").doesNotExist())
                .andExpect(jsonPath("$.data.assets[0].resourceType").doesNotExist());

        ArgumentCaptor<CreateFromTemplateCommand> captor = ArgumentCaptor.forClass(CreateFromTemplateCommand.class);
        verify(cvDocumentUseCases).createFromTemplate(captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("My Backend CV");
        assertThat(captor.getValue().ownerId()).isEqualTo(OWNER_ID);

        // Idempotent replay returns 200 OK
        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(DOC_ID));
    }

    @Test
    @DisplayName("POST /api/v1/cv-documents creates from raw content (201) and handles key reuse (409)")
    void createFromContentAndKeyReuseConflict() throws Exception {
        CvDocument doc = sampleDocument(1);
        when(cvDocumentUseCases.createFromContent(any(CreateFromContentCommand.class)))
                .thenReturn(new CvCreateResult(doc, List.of(), false))
                .thenThrow(new CvRequestKeyReusedException("clientRequestId already used with a different payload"));

        String body = objectMapper.writeValueAsString(Map.of(
                "clientRequestId", REQUEST_UUID,
                "title", "Custom Content CV",
                "source", Map.of(
                        "kind", "content",
                        "schemaVersion", 1,
                        "content", doc.content()
                )
        ));

        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(DOC_ID));

        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CV_REQUEST_KEY_REUSED"))
                .andExpect(jsonPath("$.error.details").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/cv-documents rejects payloads > 1 MiB with 413 PAYLOAD_TOO_LARGE and invalid DTO with 422")
    void createRejectsOversizedPayloadAndInvalidValidation() throws Exception {
        String largePadding = "x".repeat(CvDocumentController.MAX_JSON_PAYLOAD_BYTES + 100);
        byte[] oversizedPayload = ("{\"clientRequestId\":\"" + REQUEST_UUID + "\",\"title\":\"" + largePadding + "\"}")
                .getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversizedPayload))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error.code").value("PAYLOAD_TOO_LARGE"));

        String invalidBody = objectMapper.writeValueAsString(Map.of(
                "clientRequestId", "not-a-uuid",
                "title", "   ",
                "source", Map.of("kind", "unknown")
        ));

        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors").isArray());
    }

    @Test
    @DisplayName("GET /api/v1/cv-documents returns paginated summary items without content and validates page bounds")
    void listDocumentsReturnsPagedSummaryAndValidatesParams() throws Exception {
        Instant created = Instant.parse("2026-10-20T21:05:00Z");
        Instant updated = Instant.parse("2026-10-20T21:06:00Z");
        CvDocumentSummary summary = new CvDocumentSummary(
                DOC_ID, OWNER_ID, "My Backend CV", "modern-1", "vi", 1, 3, created, updated);
        when(cvDocumentUseCases.listDocuments(OWNER_ID, 1, 10))
                .thenReturn(new CvPage<>(List.of(summary), 1, 10, 15, 2));

        mockMvc.perform(get("/api/v1/cv-documents?page=2&pageSize=10")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].id").value(DOC_ID))
                .andExpect(jsonPath("$.data.items[0].source").value("editor"))
                .andExpect(jsonPath("$.data.items[0].title").value("My Backend CV"))
                .andExpect(jsonPath("$.data.items[0].templateId").value("modern-1"))
                .andExpect(jsonPath("$.data.items[0].locale").value("vi"))
                .andExpect(jsonPath("$.data.items[0].version").value(3))
                .andExpect(jsonPath("$.data.items[0].createdAt").value("2026-10-20T21:05:00Z"))
                .andExpect(jsonPath("$.data.items[0].updatedAt").value("2026-10-20T21:06:00Z"))
                .andExpect(jsonPath("$.data.items[0].content").doesNotExist())
                .andExpect(jsonPath("$.data.meta.page").value(2))
                .andExpect(jsonPath("$.data.meta.pageSize").value(10))
                .andExpect(jsonPath("$.data.meta.totalItems").value(15))
                .andExpect(jsonPath("$.data.meta.totalPages").value(2));

        mockMvc.perform(get("/api/v1/cv-documents?page=0&pageSize=20")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/cv-documents?page=1&pageSize=101")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("GET /api/v1/cv-documents/{id} returns document (200) or 404 when not found")
    void getDocumentReturns200Or404() throws Exception {
        when(cvDocumentUseCases.getDocument(OWNER_ID, DOC_ID))
                .thenReturn(new CvDocumentResult(sampleDocument(2), List.of(sampleAsset())));
        when(cvDocumentUseCases.getDocument(OWNER_ID, "missing-id"))
                .thenThrow(new CvDocumentNotFoundException("CV document not found: missing-id"));

        mockMvc.perform(get("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(DOC_ID))
                .andExpect(jsonPath("$.data.version").value(2));

        mockMvc.perform(get("/api/v1/cv-documents/missing-id")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CV_DOCUMENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("PUT /api/v1/cv-documents/{id} updates document (200), ignores server fields, handles 409 CAS, 413, and 422")
    void updateDocumentHandlesSuccessConflictPayloadLimitAndImmutableTemplate() throws Exception {
        CvDocument updated = sampleDocument(2);
        when(cvDocumentUseCases.updateDocument(any(UpdateCvDocumentCommand.class)))
                .thenReturn(new CvDocumentResult(updated, List.of()))
                .thenThrow(new CvVersionConflictException(DOC_ID, 1, 2))
                .thenThrow(new CvTemplateImmutableException("Cannot change templateId"));

        String validBody = objectMapper.writeValueAsString(Map.of(
                "expectedVersion", 1,
                "schemaVersion", 1,
                "title", "My Backend CV",
                "ownerId", "attacker-id",
                "version", 999,
                "createdAt", "2020-01-01T00:00:00Z",
                "updatedAt", "2020-01-01T00:00:00Z",
                "assets", List.of(),
                "content", updated.content()
        ));

        mockMvc.perform(put("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.ownerId").doesNotExist());

        // CAS conflict returns 409 with details
        mockMvc.perform(put("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CV_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.error.details.documentId").value(DOC_ID))
                .andExpect(jsonPath("$.error.details.expectedVersion").value(1))
                .andExpect(jsonPath("$.error.details.currentVersion").value(2));

        // Immutable templateId returns 422 CV_TEMPLATE_IMMUTABLE
        mockMvc.perform(put("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("CV_TEMPLATE_IMMUTABLE"));

        // Payload > 1 MiB returns 413 PAYLOAD_TOO_LARGE
        byte[] oversized = ("{\"title\":\"" + "y".repeat(CvDocumentController.MAX_JSON_PAYLOAD_BYTES + 10) + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(put("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversized))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error.code").value("PAYLOAD_TOO_LARGE"));

        // schemaVersion != 1 returns 422 VALIDATION_FAILED
        String badSchemaBody = objectMapper.writeValueAsString(Map.of(
                "expectedVersion", 1,
                "schemaVersion", 2,
                "title", "Bad Schema",
                "content", updated.content()
        ));
        mockMvc.perform(put("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badSchemaBody))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("DELETE /api/v1/cv-documents/{id}?expectedVersion=7 returns 204 and validates expectedVersion")
    void deleteDocumentReturns204AndValidatesVersion() throws Exception {
        doNothing()
                .doThrow(new CvVersionConflictException(DOC_ID, 7, 8))
                .when(cvDocumentUseCases).deleteDocument(any(DeleteCvDocumentCommand.class));

        mockMvc.perform(delete("/api/v1/cv-documents/" + DOC_ID + "?expectedVersion=7")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        ArgumentCaptor<DeleteCvDocumentCommand> captor = ArgumentCaptor.forClass(DeleteCvDocumentCommand.class);
        verify(cvDocumentUseCases).deleteDocument(captor.capture());
        assertThat(captor.getValue().expectedVersion()).isEqualTo(7);

        mockMvc.perform(delete("/api/v1/cv-documents/" + DOC_ID + "?expectedVersion=7")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CV_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.error.details.expectedVersion").value(7))
                .andExpect(jsonPath("$.error.details.currentVersion").value(8));

        // Missing or invalid expectedVersion -> 422 VALIDATION_FAILED
        mockMvc.perform(delete("/api/v1/cv-documents/" + DOC_ID)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        mockMvc.perform(delete("/api/v1/cv-documents/" + DOC_ID + "?expectedVersion=0")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        mockMvc.perform(delete("/api/v1/cv-documents/" + DOC_ID + "?expectedVersion=abc")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("POST /api/v1/cv-documents/{id}/duplicate maps expectedVersion to sourceVersion and handles 201 vs 200")
    void duplicateDocumentMapsSourceVersionAndHandlesReplay() throws Exception {
        CvDocument copy = sampleDocument(1);
        when(cvDocumentUseCases.duplicateDocument(any(DuplicateCvDocumentCommand.class)))
                .thenReturn(new CvCreateResult(copy, List.of(), false))
                .thenReturn(new CvCreateResult(copy, List.of(), true));

        String body = objectMapper.writeValueAsString(Map.of(
                "expectedVersion", 4,
                "clientRequestId", REQUEST_UUID,
                "title", "Copied CV"
        ));

        mockMvc.perform(post("/api/v1/cv-documents/" + DOC_ID + "/duplicate")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(DOC_ID));

        ArgumentCaptor<DuplicateCvDocumentCommand> captor = ArgumentCaptor.forClass(DuplicateCvDocumentCommand.class);
        verify(cvDocumentUseCases).duplicateDocument(captor.capture());
        assertThat(captor.getValue().sourceVersion()).isEqualTo(4);
        assertThat(captor.getValue().sourceDocumentId()).isEqualTo(DOC_ID);

        mockMvc.perform(post("/api/v1/cv-documents/" + DOC_ID + "/duplicate")
                        .header("Authorization", AUTH_CANDIDATE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("POST /api/v1/cv-documents/{id}/assets/avatar uploads avatar (201), enforces 2 MiB limit (422), and maps 503")
    void uploadAvatarEnforces2MibAndMapsAssetDto() throws Exception {
        CvAsset asset = sampleAsset();
        when(cvDocumentUseCases.uploadAvatar(any()))
                .thenReturn(asset)
                .thenThrow(new CvAssetInvalidException("Corrupt image"))
                .thenThrow(new CvServiceUnavailableException("Storage unavailable"));

        MockMultipartFile validFile = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[]{1, 2, 3, 4});

        mockMvc.perform(multipart("/api/v1/cv-documents/" + DOC_ID + "/assets/avatar")
                        .file(validFile)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(ASSET_ID))
                .andExpect(jsonPath("$.data.url").value("/api/v1/cv-documents/" + DOC_ID + "/media/" + ASSET_ID))
                .andExpect(jsonPath("$.data.mimeType").value("image/png"))
                .andExpect(jsonPath("$.data.width").value(256))
                .andExpect(jsonPath("$.data.height").value(256))
                .andExpect(jsonPath("$.data.sizeBytes").value(1024));

        // Corrupt image from domain -> 422 CV_ASSET_INVALID
        mockMvc.perform(multipart("/api/v1/cv-documents/" + DOC_ID + "/assets/avatar")
                        .file(validFile)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("CV_ASSET_INVALID"));

        // Storage unavailable -> 503 SERVICE_UNAVAILABLE
        mockMvc.perform(multipart("/api/v1/cv-documents/" + DOC_ID + "/assets/avatar")
                        .file(validFile)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));

        // > 2 MiB rejected at web boundary with 422 CV_ASSET_INVALID (without calling use case a 4th time)
        byte[] over2Mib = new byte[(2 * 1024 * 1024) + 1];
        MockMultipartFile oversizedFile = new MockMultipartFile(
                "file", "big.png", "image/png", over2Mib);
        mockMvc.perform(multipart("/api/v1/cv-documents/" + DOC_ID + "/assets/avatar")
                        .file(oversizedFile)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("CV_ASSET_INVALID"));

        // Missing file part -> 422 VALIDATION_FAILED
        mockMvc.perform(multipart("/api/v1/cv-documents/" + DOC_ID + "/assets/avatar")
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("GET /api/v1/cv-documents/{id}/media/{assetId} streams raw bytes with security headers and maps 404/503")
    void getMediaStreamsRawBytesAndHeaders() throws Exception {
        byte[] rawPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
        when(cvDocumentUseCases.getMedia(OWNER_ID, DOC_ID, ASSET_ID))
                .thenReturn(new CvMediaData(rawPng, "image/png"))
                .thenThrow(new CvDocumentNotFoundException("CV asset not found"))
                .thenThrow(new CvServiceUnavailableException("Storage down"));

        mockMvc.perform(get("/api/v1/cv-documents/" + DOC_ID + "/media/" + ASSET_ID)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(rawPng));

        mockMvc.perform(get("/api/v1/cv-documents/" + DOC_ID + "/media/" + ASSET_ID)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CV_DOCUMENT_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/cv-documents/" + DOC_ID + "/media/" + ASSET_ID)
                        .header("Authorization", AUTH_CANDIDATE))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    @DisplayName("CV document endpoints enforce authentication (401) and ROLE_CANDIDATE (403)")
    void cvDocumentEndpointsEnforceSecurityRoles() throws Exception {
        mockMvc.perform(get("/api/v1/cv-documents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/cv-documents")
                        .header("Authorization", AUTH_RECRUITER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mockMvc.perform(post("/api/v1/cv-documents")
                        .header("Authorization", AUTH_RECRUITER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        verify(cvDocumentUseCases, never()).listDocuments(any(), any(Integer.class), any(Integer.class));
    }

    private void mockToken(String bearerHeader, String userId, List<String> roles) {
        Claims claims = Jwts.claims()
                .subject(userId)
                .add("roles", roles)
                .build();
        when(jwtClaimsVerifier.verify(bearerHeader)).thenReturn(claims);
    }

    private static CvDocument sampleDocument(int version) {
        return new CvDocument(
                DOC_ID,
                OWNER_ID,
                "My Backend CV",
                "modern-1",
                "vi",
                1,
                version,
                Map.of(
                        "type", "doc",
                        "attrs", Map.of("templateId", "modern-1", "locale", "vi", "schemaVersion", 1),
                        "content", List.of()
                ),
                List.of(ASSET_ID),
                new CvCreationInfo(CvOperationType.CREATE_TEMPLATE, null, null, REQUEST_UUID, "hash-1"),
                false,
                Instant.parse("2026-10-20T21:05:00Z"),
                Instant.parse("2026-10-20T21:06:00Z"),
                null
        );
    }

    private static CvAsset sampleAsset() {
        return new CvAsset(
                ASSET_ID,
                OWNER_ID,
                "AVATAR",
                "cloudinary",
                "searchjob/private/cv/avatar-222",
                "authenticated",
                "image/png",
                256,
                256,
                1024L,
                Instant.parse("2026-10-20T21:05:30Z")
        );
    }
}
