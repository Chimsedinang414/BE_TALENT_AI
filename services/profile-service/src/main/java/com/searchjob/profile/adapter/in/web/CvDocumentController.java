package com.searchjob.profile.adapter.in.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.adapter.in.web.dto.request.CreateCvDocumentRequest;
import com.searchjob.profile.adapter.in.web.dto.request.DuplicateCvDocumentRequest;
import com.searchjob.profile.adapter.in.web.dto.request.UpdateCvDocumentRequest;
import com.searchjob.profile.adapter.in.web.dto.response.CvErrorResponse;
import com.searchjob.profile.adapter.in.web.mapper.CvWebMapper;
import com.searchjob.profile.application.port.in.CvDocumentUseCases;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromContentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromTemplateCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvCreateResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvDocumentResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.DeleteCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.UploadCvAvatarCommand;
import com.searchjob.profile.domain.exception.CvPayloadTooLargeException;
import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvAsset;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvPage;
import com.searchjob.profile.security.ProfilePrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/**
 * Inbound REST adapter for creating, editing, listing, duplicating, deleting, and serving media of CV documents.
 */
@RestController
@RequestMapping("/api/v1/cv-documents")
@Tag(name = "CV Editor Documents", description = "Quản lý tài liệu CV editor, optimistic locking và ảnh đại diện CV")
@SecurityRequirement(name = "Bearer Authentication")
@ApiResponse(
        responseCode = "401",
        description = "Chưa xác thực hoặc token không hợp lệ",
        content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
@ApiResponse(
        responseCode = "403",
        description = "Yêu cầu quyền ROLE_CANDIDATE",
        content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
public class CvDocumentController {

    public static final int MAX_JSON_PAYLOAD_BYTES = 1_048_576;
    private static final int MAX_PAGE_SIZE = 100;

    private final CvDocumentUseCases cvDocumentUseCases;
    private final CvWebMapper cvWebMapper;
    private final ObjectMapper objectMapper;

    @Autowired
    public CvDocumentController(
            CvDocumentUseCases cvDocumentUseCases,
            CvWebMapper cvWebMapper,
            ObjectMapper objectMapper
    ) {
        this.cvDocumentUseCases = cvDocumentUseCases;
        this.cvWebMapper = cvWebMapper;
        this.objectMapper = objectMapper;
    }

    public CvDocumentController(CvDocumentUseCases cvDocumentUseCases) {
        this(cvDocumentUseCases, new CvWebMapper(), new ObjectMapper().findAndRegisterModules());
    }

    @Operation(
            summary = "Tạo tài liệu CV mới",
            description = "Khởi tạo CV từ template hoặc nội dung Tiptap có sẵn. Hỗ trợ idempotency qua clientRequestId."
    )
    @ApiResponse(responseCode = "201", description = "Tạo CV mới thành công")
    @ApiResponse(responseCode = "200", description = "Trả lại kết quả idempotent replay của yêu cầu trước đó")
    @ApiResponse(responseCode = "409", description = "clientRequestId bị tái sử dụng với payload khác", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "413", description = "Payload JSON vượt quá 1 MiB", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Dữ liệu đầu vào hoặc cấu trúc CV không hợp lệ", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> create(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            HttpServletRequest httpRequest,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(schema = @Schema(implementation = CreateCvDocumentRequest.class)))
            @RequestBody(required = false) byte[] rawBody
    ) {
        enforceJsonPayloadLimit(httpRequest, rawBody);
        CreateCvDocumentRequest request = parseJsonBody(httpRequest, rawBody, CreateCvDocumentRequest.class);
        Object command = cvWebMapper.toCreateCommand(principal.userId(), request);
        CvCreateResult result = switch (command) {
            case CreateFromTemplateCommand templateCmd -> cvDocumentUseCases.createFromTemplate(templateCmd);
            case CreateFromContentCommand contentCmd -> cvDocumentUseCases.createFromContent(contentCmd);
            default -> throw new IllegalStateException("Unexpected create command type: " + command.getClass());
        };
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .body(cvWebMapper.envelope(cvWebMapper.toDocumentResponse(result.toDocumentResult())));
    }

    @Operation(
            summary = "Danh sách tài liệu CV editor của ứng viên",
            description = "Trả về danh sách phân trang các tài liệu CV editor đang hoạt động (không bao gồm cây nội dung content)."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách CV thành công")
    @ApiResponse(responseCode = "422", description = "Tham số phân trang không hợp lệ", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @GetMapping
    public Map<String, Object> list(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "pageSize", defaultValue = "20") int pageSize
    ) {
        if (page < 1) {
            throw new CvValidationException("page must be >= 1", "page", "VALIDATION_FAILED");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new CvValidationException(
                    "pageSize must be between 1 and " + MAX_PAGE_SIZE, "pageSize", "VALIDATION_FAILED");
        }
        CvPage<CvDocumentSummary> result = cvDocumentUseCases.listDocuments(principal.userId(), page - 1, pageSize);
        return cvWebMapper.envelope(cvWebMapper.toDocumentListResponse(result, page));
    }

    @Operation(
            summary = "Lấy chi tiết tài liệu CV editor",
            description = "Trả về nội dung Tiptap và danh sách tài nguyên ảnh đính kèm của CV thuộc về ứng viên."
    )
    @ApiResponse(responseCode = "200", description = "Lấy chi tiết CV thành công")
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài liệu CV", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @GetMapping("/{id}")
    public Map<String, Object> get(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id
    ) {
        CvDocumentResult result = cvDocumentUseCases.getDocument(principal.userId(), id);
        return cvWebMapper.envelope(cvWebMapper.toDocumentResponse(result));
    }

    @Operation(
            summary = "Cập nhật tài liệu CV editor",
            description = "Cập nhật toàn bộ nội dung Tiptap và tiêu đề CV với kiểm tra phiên bản CAS (expectedVersion)."
    )
    @ApiResponse(responseCode = "200", description = "Cập nhật CV thành công")
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài liệu CV", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Xung đột phiên bản CAS", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "413", description = "Payload JSON vượt quá 1 MiB", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Dữ liệu không hợp lệ hoặc cố gắng đổi templateId", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> update(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,
            HttpServletRequest httpRequest,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(schema = @Schema(implementation = UpdateCvDocumentRequest.class)))
            @RequestBody(required = false) byte[] rawBody
    ) {
        enforceJsonPayloadLimit(httpRequest, rawBody);
        UpdateCvDocumentRequest request = parseJsonBody(httpRequest, rawBody, UpdateCvDocumentRequest.class);
        CvDocumentResult result = cvDocumentUseCases.updateDocument(
                cvWebMapper.toUpdateCommand(principal.userId(), id, request));
        return cvWebMapper.envelope(cvWebMapper.toDocumentResponse(result));
    }

    @Operation(
            summary = "Xóa mềm tài liệu CV editor",
            description = "Xóa mềm tài liệu CV nếu phiên bản khớp với expectedVersion."
    )
    @ApiResponse(responseCode = "204", description = "Xóa CV thành công")
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài liệu CV", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Xung đột phiên bản CAS", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "expectedVersion thiếu hoặc không hợp lệ", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,
            @RequestParam("expectedVersion") int expectedVersion
    ) {
        if (expectedVersion < 1) {
            throw new CvValidationException("expectedVersion must be >= 1", "expectedVersion", "VALIDATION_FAILED");
        }
        cvDocumentUseCases.deleteDocument(new DeleteCvDocumentCommand(principal.userId(), id, expectedVersion));
        return ResponseEntity.noContent().build();
    }

    @Operation(
            summary = "Nhân bản tài liệu CV editor",
            description = "Tạo bản sao độc lập của một tài liệu CV hiện có với kiểm tra expectedVersion và idempotency."
    )
    @ApiResponse(responseCode = "201", description = "Nhân bản CV thành công")
    @ApiResponse(responseCode = "200", description = "Trả lại kết quả idempotent replay của yêu cầu trước đó")
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài liệu CV nguồn", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Xung đột phiên bản nguồn hoặc tái sử dụng clientRequestId", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Dữ liệu đầu vào không hợp lệ", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @PostMapping(path = "/{id}/duplicate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> duplicate(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,
            @RequestBody DuplicateCvDocumentRequest request
    ) {
        CvCreateResult result = cvDocumentUseCases.duplicateDocument(
                cvWebMapper.toDuplicateCommand(principal.userId(), id, request));
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .body(cvWebMapper.envelope(cvWebMapper.toDocumentResponse(result.toDocumentResult())));
    }

    @Operation(
            summary = "Tải lên ảnh đại diện riêng tư cho CV",
            description = "Tải lên ảnh JPEG/PNG/WebP tối đa 2 MiB gắn vào CV mà không làm tăng version tài liệu."
    )
    @ApiResponse(responseCode = "201", description = "Tải lên ảnh đại diện thành công")
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài liệu CV", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Ảnh không hợp lệ hoặc vượt quá 2 MiB", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "Dịch vụ lưu trữ media tạm thời không khả dụng", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @PostMapping(path = "/{id}/assets/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadAvatar(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,
            @RequestPart("file") MultipartFile file
    ) {
        FilePayload payload = cvWebMapper.toAvatarFilePayload(file);
        CvAsset asset = cvDocumentUseCases.uploadAvatar(new UploadCvAvatarCommand(principal.userId(), id, payload));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(cvWebMapper.envelope(cvWebMapper.toAssetResponse(id, asset)));
    }

    @Operation(
            summary = "Tải nội dung nhị phân của ảnh đại diện CV",
            description = "Phục vụ bytes ảnh gốc với header bảo mật private, no-store và nosniff cho chủ sở hữu CV."
    )
    @ApiResponse(responseCode = "200", description = "Trả về dữ liệu ảnh nhị phân")
    @ApiResponse(responseCode = "404", description = "Không tìm thấy tài liệu CV hoặc ảnh", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "Dịch vụ lưu trữ media tạm thời không khả dụng", content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
    @GetMapping("/{id}/media/{assetId}")
    public ResponseEntity<byte[]> getMedia(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,
            @PathVariable String assetId
    ) {
        CvMediaData media = cvDocumentUseCases.getMedia(principal.userId(), id, assetId);
        MediaType contentType = parseMediaTypeSafely(media.mimeType());
        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(media.content());
    }

    private void enforceJsonPayloadLimit(HttpServletRequest request, byte[] rawBody) {
        long contentLength = request.getContentLengthLong();
        if (contentLength > MAX_JSON_PAYLOAD_BYTES
                || (rawBody != null && rawBody.length > MAX_JSON_PAYLOAD_BYTES)) {
            throw new CvPayloadTooLargeException("CV document payload must not exceed 1 MiB");
        }
    }

    private <T> T parseJsonBody(HttpServletRequest request, byte[] rawBody, Class<T> targetType) {
        if (rawBody == null || rawBody.length == 0) {
            throw new HttpMessageNotReadableException(
                    "Request body is required", new ServletServerHttpRequest(request));
        }
        try {
            return objectMapper.readValue(rawBody, targetType);
        } catch (JsonProcessingException ex) {
            throw new HttpMessageNotReadableException(
                    "Invalid JSON request body", ex, new ServletServerHttpRequest(request));
        } catch (IOException ex) {
            throw new HttpMessageNotReadableException(
                    "Unable to read JSON request body", ex, new ServletServerHttpRequest(request));
        }
    }

    private static MediaType parseMediaTypeSafely(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(mimeType);
        } catch (IllegalArgumentException ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
