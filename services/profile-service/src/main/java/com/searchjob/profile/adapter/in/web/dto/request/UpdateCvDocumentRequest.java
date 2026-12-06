package com.searchjob.profile.adapter.in.web.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * HTTP request payload for CAS-protected full updates of an existing CV document.
 * Ignores server-owned fields such as ownerId, assets, createdAt, updatedAt, and version.
 */
@Schema(description = "Yêu cầu cập nhật nội dung CV với optimistic locking (CAS)")
public record UpdateCvDocumentRequest(
        @Schema(description = "Phiên bản hiện tại kỳ vọng của tài liệu (>= 1)", example = "1")
        Integer expectedVersion,

        @Schema(description = "Phiên bản schema Tiptap (phải bằng 1)", example = "1")
        Integer schemaVersion,

        @Schema(description = "Tiêu đề CV (sau trim từ 1 đến 150 ký tự)", example = "Updated Backend CV")
        String title,

        @Schema(description = "Mã template (không được phép thay đổi)", example = "modern-1")
        String templateId,

        @Schema(description = "Ngôn ngữ của CV", example = "vi")
        String locale,

        @Schema(description = "Cây JSON Tiptap mới của CV")
        JsonNode content
) {
}
