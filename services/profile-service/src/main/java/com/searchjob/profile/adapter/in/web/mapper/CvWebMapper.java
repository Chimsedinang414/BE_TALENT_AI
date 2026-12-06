package com.searchjob.profile.adapter.in.web.mapper;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.adapter.in.web.dto.request.CreateCvDocumentRequest;
import com.searchjob.profile.adapter.in.web.dto.request.DuplicateCvDocumentRequest;
import com.searchjob.profile.adapter.in.web.dto.request.UpdateCvDocumentRequest;
import com.searchjob.profile.adapter.in.web.dto.response.CvAssetResponse;
import com.searchjob.profile.adapter.in.web.dto.response.CvDesignResponse;
import com.searchjob.profile.adapter.in.web.dto.response.CvDocumentListResponse;
import com.searchjob.profile.adapter.in.web.dto.response.CvDocumentResponse;
import com.searchjob.profile.adapter.in.web.dto.response.CvTemplateCatalogResponse;
import com.searchjob.profile.adapter.in.web.dto.response.CvTemplateItemResponse;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromContentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromTemplateCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvDocumentResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.DuplicateCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.UpdateCvDocumentCommand;
import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.exception.CvValidationException.FieldError;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvAsset;
import com.searchjob.profile.domain.model.cv.CvDesign;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvPage;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Translates HTTP requests and domain models for CV Editor endpoints.
 */
@Component
public class CvWebMapper {

    public static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;
    private static final int MAX_TITLE_LENGTH = 150;
    private static final int SUPPORTED_SCHEMA_VERSION = 1;
    private static final String SOURCE_EDITOR = "editor";
    private static final TypeReference<Map<String, Object>> MAP_TYPE_REF = new TypeReference<>() {};
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    );

    private final ObjectMapper objectMapper;

    @Autowired
    public CvWebMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public CvWebMapper() {
        this(new ObjectMapper().findAndRegisterModules());
    }

    public Map<String, Object> envelope(Object data) {
        return Map.of("success", true, "data", data);
    }

    public CvTemplateCatalogResponse toTemplateCatalogResponse(CvTemplateCatalog catalog) {
        List<CvTemplateItemResponse> items = catalog.templates().stream()
                .map(this::toTemplateItemResponse)
                .toList();
        return new CvTemplateCatalogResponse(catalog.schemaVersion(), items);
    }

    private CvTemplateItemResponse toTemplateItemResponse(CvTemplateItem item) {
        return new CvTemplateItemResponse(
                item.id(),
                item.name(),
                item.previewAssetKey(),
                item.supportedLocales(),
                toDesignResponse(item.defaultDesign())
        );
    }

    private CvDesignResponse toDesignResponse(CvDesign design) {
        if (design == null) {
            return null;
        }
        return new CvDesignResponse(
                design.fontFamily(),
                design.fontSizePx(),
                design.lineHeight(),
                design.accentColor(),
                design.sectionSpacingPx()
        );
    }

    public CvDocumentResponse toDocumentResponse(CvDocumentResult result) {
        CvDocument doc = result.document();
        List<CvAssetResponse> assets = result.assets().stream()
                .map(asset -> toAssetResponse(doc.id(), asset))
                .toList();
        return new CvDocumentResponse(
                doc.id(),
                doc.version(),
                doc.schemaVersion(),
                doc.title(),
                doc.content(),
                assets,
                doc.createdAt(),
                doc.updatedAt()
        );
    }

    public CvAssetResponse toAssetResponse(String documentId, CvAsset asset) {
        return new CvAssetResponse(
                asset.id(),
                "/api/v1/cv-documents/" + documentId + "/media/" + asset.id(),
                asset.mimeType(),
                asset.width(),
                asset.height(),
                asset.sizeBytes()
        );
    }

    public CvDocumentListResponse toDocumentListResponse(CvPage<CvDocumentSummary> page, int requestedPage) {
        List<CvDocumentListResponse.Item> items = page.items().stream()
                .map(summary -> new CvDocumentListResponse.Item(
                        summary.id(),
                        SOURCE_EDITOR,
                        summary.title(),
                        summary.templateId(),
                        summary.locale(),
                        summary.version(),
                        summary.createdAt(),
                        summary.updatedAt()
                ))
                .toList();
        CvDocumentListResponse.Meta meta = new CvDocumentListResponse.Meta(
                requestedPage,
                page.size(),
                page.totalElements(),
                page.totalPages()
        );
        return new CvDocumentListResponse(items, meta);
    }

    public FilePayload toAvatarFilePayload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CvAssetInvalidException("Avatar image file is required");
        }
        long size = file.getSize();
        if (size > MAX_AVATAR_BYTES) {
            throw new CvAssetInvalidException("Avatar image must not exceed 2 MiB");
        }
        try {
            byte[] bytes = file.getBytes();
            if (bytes.length == 0) {
                throw new CvAssetInvalidException("Avatar image file is required");
            }
            if (bytes.length > MAX_AVATAR_BYTES) {
                throw new CvAssetInvalidException("Avatar image must not exceed 2 MiB");
            }
            return new FilePayload(file.getOriginalFilename(), file.getContentType(), bytes.length, bytes);
        } catch (IOException ex) {
            throw new CvAssetInvalidException("Unable to read uploaded avatar file", ex);
        }
    }

    public Object toCreateCommand(String ownerId, CreateCvDocumentRequest request) {
        if (request == null) {
            throw new CvValidationException("Request body is required");
        }
        List<FieldError> errors = new ArrayList<>();
        String clientRequestId = validateUuid(request.clientRequestId(), "clientRequestId", errors);
        String title = validateTitle(request.title(), errors);

        CreateCvDocumentRequest.Source source = request.source();
        if (source == null) {
            errors.add(new FieldError("source", "VALIDATION_FAILED", "source is required"));
            throw new CvValidationException("Request validation failed", errors);
        }

        String kind = normalizeBlankToNull(source.kind());
        if (kind == null) {
            errors.add(new FieldError("source.kind", "VALIDATION_FAILED", "source.kind is required"));
            throw new CvValidationException("Request validation failed", errors);
        }

        if ("template".equals(kind)) {
            String templateId = normalizeBlankToNull(source.templateId());
            if (templateId == null) {
                errors.add(new FieldError("source.templateId", "VALIDATION_FAILED", "source.templateId is required"));
            }
            if (!errors.isEmpty()) {
                throw new CvValidationException("Request validation failed", errors);
            }
            return new CreateFromTemplateCommand(
                    ownerId,
                    templateId,
                    normalizeBlankToNull(source.locale()),
                    title,
                    clientRequestId
            );
        }

        if ("content".equals(kind)) {
            if (source.schemaVersion() != null && source.schemaVersion() != SUPPORTED_SCHEMA_VERSION) {
                errors.add(new FieldError("source.schemaVersion", "VALIDATION_FAILED",
                        "Unsupported schemaVersion: " + source.schemaVersion()));
            }
            Map<String, Object> contentMap = extractContentObject(source.content(), "source.content", errors);
            if (!errors.isEmpty()) {
                throw new CvValidationException("Request validation failed", errors);
            }
            return new CreateFromContentCommand(
                    ownerId,
                    title,
                    normalizeBlankToNull(source.templateId()),
                    normalizeBlankToNull(source.locale()),
                    source.schemaVersion(),
                    contentMap,
                    clientRequestId
            );
        }

        errors.add(new FieldError("source.kind", "VALIDATION_FAILED",
                "source.kind must be 'template' or 'content'"));
        throw new CvValidationException("Request validation failed", errors);
    }

    public UpdateCvDocumentCommand toUpdateCommand(String ownerId, String documentId, UpdateCvDocumentRequest request) {
        if (request == null) {
            throw new CvValidationException("Request body is required");
        }
        List<FieldError> errors = new ArrayList<>();
        if (request.expectedVersion() == null || request.expectedVersion() < 1) {
            errors.add(new FieldError("expectedVersion", "VALIDATION_FAILED", "expectedVersion must be >= 1"));
        }
        if (request.schemaVersion() == null || request.schemaVersion() != SUPPORTED_SCHEMA_VERSION) {
            errors.add(new FieldError("schemaVersion", "VALIDATION_FAILED", "schemaVersion must be 1"));
        }
        String title = validateTitle(request.title(), errors);
        Map<String, Object> contentMap = extractContentObject(request.content(), "content", errors);
        if (!errors.isEmpty()) {
            throw new CvValidationException("Request validation failed", errors);
        }
        return new UpdateCvDocumentCommand(
                ownerId,
                documentId,
                request.expectedVersion(),
                title,
                normalizeBlankToNull(request.templateId()),
                normalizeBlankToNull(request.locale()),
                request.schemaVersion(),
                contentMap
        );
    }

    public DuplicateCvDocumentCommand toDuplicateCommand(
            String ownerId, String sourceDocumentId, DuplicateCvDocumentRequest request) {
        if (request == null) {
            throw new CvValidationException("Request body is required");
        }
        List<FieldError> errors = new ArrayList<>();
        if (request.expectedVersion() == null || request.expectedVersion() < 1) {
            errors.add(new FieldError("expectedVersion", "VALIDATION_FAILED", "expectedVersion must be >= 1"));
        }
        String clientRequestId = validateUuid(request.clientRequestId(), "clientRequestId", errors);
        String title = validateTitle(request.title(), errors);
        if (!errors.isEmpty()) {
            throw new CvValidationException("Request validation failed", errors);
        }
        return new DuplicateCvDocumentCommand(
                ownerId,
                sourceDocumentId,
                request.expectedVersion(),
                title,
                clientRequestId
        );
    }

    private Map<String, Object> extractContentObject(JsonNode contentNode, String fieldName, List<FieldError> errors) {
        if (contentNode == null || contentNode.isNull()) {
            errors.add(new FieldError(fieldName, "VALIDATION_FAILED", fieldName + " is required"));
            return null;
        }
        if (!contentNode.isObject() || contentNode.isEmpty()) {
            errors.add(new FieldError(fieldName, "VALIDATION_FAILED", fieldName + " must be a non-empty JSON object"));
            return null;
        }
        return objectMapper.convertValue(contentNode, MAP_TYPE_REF);
    }

    private static String validateTitle(String rawTitle, List<FieldError> errors) {
        String trimmed = rawTitle == null ? null : rawTitle.trim();
        if (trimmed == null || trimmed.isEmpty() || trimmed.length() > MAX_TITLE_LENGTH) {
            errors.add(new FieldError("title", "VALIDATION_FAILED",
                    "title is required and must be between 1 and " + MAX_TITLE_LENGTH + " characters after trimming"));
            return null;
        }
        return trimmed;
    }

    private static String validateUuid(String rawUuid, String fieldName, List<FieldError> errors) {
        String trimmed = normalizeBlankToNull(rawUuid);
        if (trimmed == null || !UUID_PATTERN.matcher(trimmed).matches()) {
            errors.add(new FieldError(fieldName, "VALIDATION_FAILED", fieldName + " must be a valid UUID"));
            return null;
        }
        return trimmed;
    }

    private static String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
