package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.CvDocumentUseCases;
import com.searchjob.profile.application.port.out.CvAssetPersistencePort;
import com.searchjob.profile.application.port.out.CvAssetStoragePort;
import com.searchjob.profile.application.port.out.CvDocumentPersistencePort;
import com.searchjob.profile.application.port.out.CvDocumentPersistencePort.IdempotentInsertResult;
import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.exception.CvDocumentNotFoundException;
import com.searchjob.profile.domain.exception.CvRequestKeyReusedException;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.exception.CvTemplateImmutableException;
import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.exception.CvVersionConflictException;
import com.searchjob.profile.domain.exception.ProfileDomainException;
import com.searchjob.profile.domain.model.cv.CvAsset;
import com.searchjob.profile.domain.model.cv.CvCreationInfo;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvOperationType;
import com.searchjob.profile.domain.model.cv.CvPage;
import com.searchjob.profile.domain.model.cv.CvStoredAssetUpload;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import com.searchjob.profile.domain.service.CvContentValidator;
import com.searchjob.profile.domain.service.CvImageValidator;
import com.searchjob.profile.domain.service.CvImageValidator.ValidatedImage;
import com.searchjob.profile.domain.service.CvTemplateCloneSupport;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Pure Java application service managing CV document lifecycle, idempotency, CAS concurrency, and private assets.
 */
public class CvDocumentApplicationService implements CvDocumentUseCases {

    private static final String ASSET_KIND_AVATAR = "AVATAR";
    private static final String DEFAULT_LOCALE = "vi";
    private static final int MAX_PAGE_SIZE = 100;

    private final CvTemplateSeedPort seedPort;
    private final CvDocumentPersistencePort documentPersistencePort;
    private final CvAssetPersistencePort assetPersistencePort;
    private final CvAssetStoragePort assetStoragePort;

    public CvDocumentApplicationService(
            CvTemplateSeedPort seedPort,
            CvDocumentPersistencePort documentPersistencePort,
            CvAssetPersistencePort assetPersistencePort,
            CvAssetStoragePort assetStoragePort
    ) {
        this.seedPort = seedPort;
        this.documentPersistencePort = documentPersistencePort;
        this.assetPersistencePort = assetPersistencePort;
        this.assetStoragePort = assetStoragePort;
    }

    @Override
    public CvPage<CvDocumentSummary> listDocuments(String ownerId, int page, int size) {
        String validOwner = requireNonBlank(ownerId, "ownerId");
        if (page < 0) {
            throw new CvValidationException("page must be >= 0", "page", "VALIDATION_FAILED");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new CvValidationException("size must be between 1 and " + MAX_PAGE_SIZE, "size", "VALIDATION_FAILED");
        }
        return documentPersistencePort.findActivePageByOwnerId(validOwner, page, size);
    }

    @Override
    public CvDocumentResult getDocument(String ownerId, String documentId) {
        String validOwner = requireNonBlank(ownerId, "ownerId");
        String validDocId = requireNonBlank(documentId, "documentId");
        CvDocument doc = requireActiveDocument(validOwner, validDocId);
        return new CvDocumentResult(doc, loadAssetsForDocument(validOwner, doc.referencedAssetIds()));
    }

    @Override
    public CvCreateResult createFromTemplate(CreateFromTemplateCommand command) {
        if (command == null) {
            throw new CvValidationException("Request command is required");
        }
        String ownerId = requireNonBlank(command.ownerId(), "ownerId");
        String templateId = requireNonBlank(command.templateId(), "templateId");
        String locale = normalizeBlankToNull(command.locale());
        if (locale == null) {
            locale = DEFAULT_LOCALE;
        }
        String normalizedTitle = normalizeBlankToNull(command.title());
        String clientRequestId = normalizeBlankToNull(command.clientRequestId());

        String requestHash = hashCreateTemplateRequest(ownerId, templateId, locale, normalizedTitle);
        Optional<CvCreateResult> replayed = checkIdempotentReplay(ownerId, clientRequestId, requestHash);
        if (replayed.isPresent()) {
            return replayed.get();
        }

        CvTemplateItem template = requireSupportedTemplate(templateId, locale);
        Map<String, Object> seedContent = seedPort.findSeedContent(templateId)
                .orElseThrow(() -> new CvValidationException("Seed content not found for template: " + templateId,
                        "templateId", "VALIDATION_FAILED"));
        Map<String, String> sectionLabels = seedPort.getSectionLabels(locale);

        Map<String, Object> clonedContent = CvTemplateCloneSupport.cloneForLocale(
                seedContent, templateId, locale, sectionLabels);
        List<String> referencedAssetIds = CvContentValidator.validateAndExtractAssetIds(
                CvContentValidator.SUPPORTED_SCHEMA_VERSION, clonedContent);
        verifyOwnedAssets(ownerId, referencedAssetIds);

        String effectiveTitle = normalizedTitle != null ? normalizedTitle : template.name();
        Instant now = Instant.now();
        CvDocument toCreate = new CvDocument(
                UUID.randomUUID().toString(),
                ownerId,
                effectiveTitle,
                templateId,
                locale,
                CvContentValidator.SUPPORTED_SCHEMA_VERSION,
                1,
                clonedContent,
                referencedAssetIds,
                new CvCreationInfo(CvOperationType.CREATE_TEMPLATE, null, null, clientRequestId, requestHash),
                false,
                now,
                now,
                null
        );

        return persistIdempotent(toCreate, ownerId, clientRequestId, requestHash);
    }

    @Override
    public CvCreateResult createFromContent(CreateFromContentCommand command) {
        if (command == null) {
            throw new CvValidationException("Request command is required");
        }
        String ownerId = requireNonBlank(command.ownerId(), "ownerId");
        if (command.content() == null || command.content().isEmpty()) {
            throw new CvValidationException("content is required", "content", "VALIDATION_FAILED");
        }
        String title = requireNonBlank(command.title(), "title");
        int schemaVersion = command.schemaVersion() == null
                ? CvContentValidator.SUPPORTED_SCHEMA_VERSION
                : command.schemaVersion();
        String contentTemplateId = extractDocAttrString(command.content(), "templateId");
        String contentLocale = extractDocAttrString(command.content(), "locale");
        String templateId = reconcileRequiredAttr(command.templateId(), contentTemplateId, "templateId");
        String locale = reconcileRequiredAttr(command.locale(), contentLocale, "locale");
        String clientRequestId = normalizeBlankToNull(command.clientRequestId());

        String requestHash = hashCreateContentRequest(
                ownerId, title, templateId, locale, schemaVersion, command.content());
        Optional<CvCreateResult> replayed = checkIdempotentReplay(ownerId, clientRequestId, requestHash);
        if (replayed.isPresent()) {
            return replayed.get();
        }

        requireSupportedTemplate(templateId, locale);
        List<String> referencedAssetIds = CvContentValidator.validateAndExtractAssetIds(schemaVersion, command.content());
        verifyOwnedAssets(ownerId, referencedAssetIds);

        Instant now = Instant.now();
        CvDocument toCreate = new CvDocument(
                UUID.randomUUID().toString(),
                ownerId,
                title,
                templateId,
                locale,
                schemaVersion,
                1,
                command.content(),
                referencedAssetIds,
                new CvCreationInfo(CvOperationType.CREATE_CONTENT, null, null, clientRequestId, requestHash),
                false,
                now,
                now,
                null
        );

        return persistIdempotent(toCreate, ownerId, clientRequestId, requestHash);
    }

    @Override
    public CvCreateResult duplicateDocument(DuplicateCvDocumentCommand command) {
        if (command == null) {
            throw new CvValidationException("Request command is required");
        }
        String ownerId = requireNonBlank(command.ownerId(), "ownerId");
        String sourceDocumentId = requireNonBlank(command.sourceDocumentId(), "sourceDocumentId");
        String normalizedTitle = normalizeBlankToNull(command.title());
        String clientRequestId = normalizeBlankToNull(command.clientRequestId());

        // Replay check MUST happen before checking source document existence or sourceVersion.
        String requestHash = hashDuplicateRequest(ownerId, sourceDocumentId, command.sourceVersion(), normalizedTitle);
        Optional<CvCreateResult> replayed = checkIdempotentReplay(ownerId, clientRequestId, requestHash);
        if (replayed.isPresent()) {
            return replayed.get();
        }

        CvDocument source = requireActiveDocument(ownerId, sourceDocumentId);
        if (command.sourceVersion() != null && !command.sourceVersion().equals(source.version())) {
            throw new CvVersionConflictException(source.id(), command.sourceVersion(), source.version());
        }

        Map<String, Object> clonedContent = CvTemplateCloneSupport.cloneWithFreshIds(source.content());
        List<String> referencedAssetIds = CvContentValidator.validateAndExtractAssetIds(
                source.schemaVersion(), clonedContent);
        verifyOwnedAssets(ownerId, referencedAssetIds);

        String effectiveTitle = normalizedTitle != null ? normalizedTitle : source.title() + " (Copy)";
        Instant now = Instant.now();
        int resolvedSourceVersion = command.sourceVersion() != null ? command.sourceVersion() : source.version();
        CvDocument toCreate = new CvDocument(
                UUID.randomUUID().toString(),
                ownerId,
                effectiveTitle,
                source.templateId(),
                source.locale(),
                source.schemaVersion(),
                1,
                clonedContent,
                referencedAssetIds,
                new CvCreationInfo(CvOperationType.DUPLICATE, source.id(), resolvedSourceVersion, clientRequestId, requestHash),
                false,
                now,
                now,
                null
        );

        return persistIdempotent(toCreate, ownerId, clientRequestId, requestHash);
    }

    @Override
    public CvDocumentResult updateDocument(UpdateCvDocumentCommand command) {
        if (command == null) {
            throw new CvValidationException("Request command is required");
        }
        String ownerId = requireNonBlank(command.ownerId(), "ownerId");
        String documentId = requireNonBlank(command.documentId(), "documentId");
        if (command.expectedVersion() < 1) {
            throw new CvValidationException("expectedVersion must be >= 1", "expectedVersion", "VALIDATION_FAILED");
        }
        if (command.content() == null || command.content().isEmpty()) {
            throw new CvValidationException("content is required", "content", "VALIDATION_FAILED");
        }

        CvDocument existing = requireActiveDocument(ownerId, documentId);

        String requestedTemplateId = normalizeBlankToNull(command.templateId());
        if (requestedTemplateId != null && !requestedTemplateId.equals(existing.templateId())) {
            throw new CvTemplateImmutableException(
                    "Cannot change templateId from '" + existing.templateId() + "' to '" + requestedTemplateId + "'");
        }
        String contentTemplateId = extractDocAttrString(command.content(), "templateId");
        if (contentTemplateId != null && !contentTemplateId.equals(existing.templateId())) {
            throw new CvTemplateImmutableException(
                    "Cannot change content templateId from '" + existing.templateId() + "' to '" + contentTemplateId + "'");
        }

        int schemaVersion = command.schemaVersion() == null
                ? existing.schemaVersion()
                : command.schemaVersion();
        List<String> referencedAssetIds = CvContentValidator.validateAndExtractAssetIds(schemaVersion, command.content());

        String contentLocale = extractDocAttrString(command.content(), "locale");
        String effectiveLocale = reconcileRequiredAttr(command.locale(), contentLocale, "locale");
        requireSupportedTemplate(existing.templateId(), effectiveLocale);

        verifyOwnedAssets(ownerId, referencedAssetIds);

        String effectiveTitle = normalizeBlankToNull(command.title());
        if (effectiveTitle == null) {
            effectiveTitle = existing.title();
        }

        CvDocument updated = new CvDocument(
                existing.id(),
                existing.ownerId(),
                effectiveTitle,
                existing.templateId(),
                effectiveLocale,
                schemaVersion,
                command.expectedVersion() + 1,
                command.content(),
                referencedAssetIds,
                existing.creationInfo(),
                false,
                existing.createdAt(),
                Instant.now(),
                null
        );

        Optional<CvDocument> casResult = documentPersistencePort.updateIfVersionMatches(
                updated, command.expectedVersion());
        if (casResult.isEmpty()) {
            Optional<CvDocument> latest = documentPersistencePort.findActiveByOwnerIdAndId(ownerId, documentId);
            if (latest.isPresent()) {
                throw new CvVersionConflictException(documentId, command.expectedVersion(), latest.get().version());
            }
            throw new CvDocumentNotFoundException("CV document not found: " + documentId);
        }

        CvDocument saved = casResult.get();
        return new CvDocumentResult(saved, loadAssetsForDocument(ownerId, saved.referencedAssetIds()));
    }

    @Override
    public void deleteDocument(DeleteCvDocumentCommand command) {
        if (command == null) {
            throw new CvValidationException("Request command is required");
        }
        String ownerId = requireNonBlank(command.ownerId(), "ownerId");
        String documentId = requireNonBlank(command.documentId(), "documentId");
        if (command.expectedVersion() < 1) {
            throw new CvValidationException("expectedVersion must be >= 1", "expectedVersion", "VALIDATION_FAILED");
        }

        boolean deleted = documentPersistencePort.softDeleteIfVersionMatches(
                ownerId, documentId, command.expectedVersion(), Instant.now());
        if (!deleted) {
            Optional<CvDocument> latest = documentPersistencePort.findActiveByOwnerIdAndId(ownerId, documentId);
            if (latest.isPresent()) {
                throw new CvVersionConflictException(documentId, command.expectedVersion(), latest.get().version());
            }
            throw new CvDocumentNotFoundException("CV document not found: " + documentId);
        }
    }

    @Override
    public CvAsset uploadAvatar(UploadCvAvatarCommand command) {
        if (command == null) {
            throw new CvValidationException("Request command is required");
        }
        String ownerId = requireNonBlank(command.ownerId(), "ownerId");
        String documentId = requireNonBlank(command.documentId(), "documentId");
        requireActiveDocument(ownerId, documentId);

        ValidatedImage validated = CvImageValidator.validate(command.file());
        if (assetStoragePort == null) {
            throw new CvServiceUnavailableException("CV asset storage service is unavailable");
        }

        String assetId = UUID.randomUUID().toString();
        CvStoredAssetUpload stored;
        try {
            stored = assetStoragePort.uploadOriginalImage(command.file(), ownerId, assetId);
        } catch (ProfileDomainException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new CvServiceUnavailableException("Failed to upload CV avatar to storage", ex);
        }

        int width = stored.width() > 0 ? stored.width() : validated.width();
        int height = stored.height() > 0 ? stored.height() : validated.height();
        long sizeBytes = stored.sizeBytes() > 0 ? stored.sizeBytes() : validated.sizeBytes();
        String mimeType = normalizeBlankToNull(stored.mimeType()) != null ? stored.mimeType() : validated.mimeType();

        CvAsset asset = new CvAsset(
                assetId,
                ownerId,
                ASSET_KIND_AVATAR,
                stored.storageProvider(),
                stored.storageKey(),
                stored.resourceType(),
                mimeType,
                width,
                height,
                sizeBytes,
                Instant.now()
        );
        return assetPersistencePort.save(asset);
    }

    @Override
    public CvMediaData getMedia(String ownerId, String documentId, String assetId) {
        String validOwner = requireNonBlank(ownerId, "ownerId");
        String validDocId = requireNonBlank(documentId, "documentId");
        String validAssetId = requireNonBlank(assetId, "assetId");

        // Verify caller owns an active document, while allowing any asset owned by the same user
        // (supports duplicated and unsaved documents referencing owner's uploaded assets).
        requireActiveDocument(validOwner, validDocId);

        CvAsset asset = assetPersistencePort.findByOwnerIdAndId(validOwner, validAssetId)
                .orElseThrow(() -> new CvDocumentNotFoundException("CV asset not found: " + validAssetId));

        if (assetStoragePort == null) {
            throw new CvServiceUnavailableException("CV asset storage service is unavailable");
        }
        try {
            return assetStoragePort.downloadBytes(asset.storageKey(), asset.resourceType());
        } catch (ProfileDomainException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new CvServiceUnavailableException("Failed to retrieve CV media from storage", ex);
        }
    }

    private Optional<CvCreateResult> checkIdempotentReplay(String ownerId, String clientRequestId, String requestHash) {
        if (clientRequestId == null) {
            return Optional.empty();
        }
        Optional<CvDocument> existingOpt = documentPersistencePort.findByOwnerIdAndClientRequestId(ownerId, clientRequestId);
        if (existingOpt.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(validateAndBuildReplay(existingOpt.get(), ownerId, requestHash));
    }

    private CvCreateResult persistIdempotent(CvDocument toCreate, String ownerId,
                                             String clientRequestId, String requestHash) {
        IdempotentInsertResult insertResult = documentPersistencePort.insertIdempotent(toCreate);
        if (!insertResult.inserted()) {
            if (clientRequestId != null) {
                return validateAndBuildReplay(insertResult.document(), ownerId, requestHash);
            }
            throw new CvRequestKeyReusedException("Conflicting document insert without idempotency key");
        }
        CvDocument saved = insertResult.document();
        return new CvCreateResult(saved, loadAssetsForDocument(ownerId, saved.referencedAssetIds()), false);
    }

    private CvCreateResult validateAndBuildReplay(CvDocument existing, String ownerId, String requestHash) {
        String storedHash = existing.creationInfo() != null ? existing.creationInfo().requestHash() : null;
        if (!Objects.equals(storedHash, requestHash)) {
            throw new CvRequestKeyReusedException("clientRequestId already used with a different request payload");
        }
        if (existing.deleted()) {
            throw new CvDocumentNotFoundException("CV document created by this request has been deleted");
        }
        return new CvCreateResult(existing, loadAssetsForDocument(ownerId, existing.referencedAssetIds()), true);
    }

    private CvDocument requireActiveDocument(String ownerId, String documentId) {
        return documentPersistencePort.findActiveByOwnerIdAndId(ownerId, documentId)
                .orElseThrow(() -> new CvDocumentNotFoundException("CV document not found: " + documentId));
    }

    private CvTemplateItem requireSupportedTemplate(String templateId, String locale) {
        CvTemplateItem template = seedPort.findTemplateById(templateId)
                .orElseThrow(() -> new CvValidationException(
                        "Unknown templateId: " + templateId, "templateId", "VALIDATION_FAILED"));
        if (!template.supportedLocales().contains(locale)) {
            throw new CvValidationException(
                    "Locale '" + locale + "' is not supported by template '" + templateId + "'",
                    "locale", "VALIDATION_FAILED");
        }
        return template;
    }

    private void verifyOwnedAssets(String ownerId, List<String> referencedAssetIds) {
        if (referencedAssetIds == null || referencedAssetIds.isEmpty()) {
            return;
        }
        List<CvAsset> owned = assetPersistencePort.findAllByOwnerIdAndIdIn(ownerId, referencedAssetIds);
        Set<String> foundIds = owned.stream().map(CvAsset::id).collect(Collectors.toSet());
        for (String requiredId : referencedAssetIds) {
            if (!foundIds.contains(requiredId)) {
                throw new CvAssetInvalidException("Referenced CV asset not found or not owned by user: " + requiredId);
            }
        }
    }

    private List<CvAsset> loadAssetsForDocument(String ownerId, List<String> referencedAssetIds) {
        if (referencedAssetIds == null || referencedAssetIds.isEmpty()) {
            return List.of();
        }
        return assetPersistencePort.findAllByOwnerIdAndIdIn(ownerId, referencedAssetIds);
    }

    private static String extractDocAttrString(Map<String, Object> content, String attrKey) {
        if (content == null) {
            return null;
        }
        Object attrsObj = content.get("attrs");
        if (!(attrsObj instanceof Map<?, ?> attrs)) {
            return null;
        }
        Object val = attrs.get(attrKey);
        return val instanceof String s ? normalizeBlankToNull(s) : null;
    }

    private static String reconcileRequiredAttr(String commandValue, String contentValue, String fieldName) {
        String cmd = normalizeBlankToNull(commandValue);
        String cnt = normalizeBlankToNull(contentValue);
        if (cmd != null && cnt != null && !cmd.equals(cnt)) {
            throw new CvValidationException(
                    fieldName + " does not match content.attrs." + fieldName,
                    fieldName, "VALIDATION_FAILED");
        }
        String resolved = cmd != null ? cmd : cnt;
        if (resolved == null) {
            throw new CvValidationException(fieldName + " is required", fieldName, "VALIDATION_FAILED");
        }
        return resolved;
    }

    private static String requireNonBlank(String value, String fieldName) {
        String normalized = normalizeBlankToNull(value);
        if (normalized == null) {
            throw new CvValidationException(fieldName + " is required", fieldName, "VALIDATION_FAILED");
        }
        return normalized;
    }

    private static String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static String hashCreateTemplateRequest(String ownerId, String templateId, String locale, String title) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operation", CvOperationType.CREATE_TEMPLATE.name());
        payload.put("ownerId", ownerId);
        payload.put("templateId", templateId);
        payload.put("locale", locale);
        payload.put("title", title);
        return sha256Canonical(payload);
    }

    private static String hashCreateContentRequest(String ownerId, String title, String templateId,
                                                   String locale, int schemaVersion, Map<String, Object> content) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operation", CvOperationType.CREATE_CONTENT.name());
        payload.put("ownerId", ownerId);
        payload.put("title", title);
        payload.put("templateId", templateId);
        payload.put("locale", locale);
        payload.put("schemaVersion", schemaVersion);
        payload.put("content", content);
        return sha256Canonical(payload);
    }

    private static String hashDuplicateRequest(String ownerId, String sourceDocumentId,
                                               Integer sourceVersion, String title) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operation", CvOperationType.DUPLICATE.name());
        payload.put("ownerId", ownerId);
        payload.put("sourceDocumentId", sourceDocumentId);
        payload.put("sourceVersion", sourceVersion);
        payload.put("title", title);
        return sha256Canonical(payload);
    }

    private static String sha256Canonical(Object value) {
        StringBuilder sb = new StringBuilder(512);
        appendCanonicalJson(value, sb);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private static void appendCanonicalJson(Object value, StringBuilder sb) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof Boolean b) {
            sb.append(b ? "true" : "false");
        } else if (value instanceof Number n) {
            sb.append(formatCanonicalNumber(n));
        } else if (value instanceof String s) {
            appendQuotedString(s, sb);
        } else if (value instanceof Map<?, ?> map) {
            sb.append('{');
            List<Map.Entry<?, ?>> entries = new ArrayList<>(map.entrySet());
            entries.sort(Comparator.comparing(e -> String.valueOf(e.getKey())));
            for (int i = 0; i < entries.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                Map.Entry<?, ?> entry = entries.get(i);
                appendQuotedString(String.valueOf(entry.getKey()), sb);
                sb.append(':');
                appendCanonicalJson(entry.getValue(), sb);
            }
            sb.append('}');
        } else if (value instanceof List<?> list) {
            sb.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                appendCanonicalJson(list.get(i), sb);
            }
            sb.append(']');
        } else {
            appendQuotedString(String.valueOf(value), sb);
        }
    }

    private static String formatCanonicalNumber(Number n) {
        if (n instanceof Integer || n instanceof Long || n instanceof Short || n instanceof Byte) {
            return Long.toString(n.longValue());
        }
        if (n instanceof BigDecimal bd) {
            BigDecimal stripped = bd.stripTrailingZeros();
            return stripped.scale() <= 0 ? stripped.toPlainString() : stripped.toString();
        }
        double d = n.doubleValue();
        if (!Double.isFinite(d)) {
            return "null";
        }
        BigDecimal stripped = BigDecimal.valueOf(d).stripTrailingZeros();
        return stripped.scale() <= 0 ? stripped.toPlainString() : stripped.toString();
    }

    private static void appendQuotedString(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        sb.append('"');
    }
}
