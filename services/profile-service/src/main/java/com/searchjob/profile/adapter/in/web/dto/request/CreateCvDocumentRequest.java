package com.searchjob.profile.adapter.in.web.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * HTTP request payload for creating a CV document from a template or from raw Tiptap content.
 */
@Schema(description = "Yêu cầu tạo tài liệu CV mới từ template hoặc nội dung có sẵn")
public record CreateCvDocumentRequest(
        @Schema(description = "UUID idempotency key từ phía client", example = "550e8400-e29b-41d4-a716-446655440000")
        String clientRequestId,

        @Schema(description = "Tiêu đề CV (sau trim từ 1 đến 150 ký tự)", example = "Backend Java CV")
        String title,

        @Schema(description = "Nguồn khởi tạo tài liệu CV")
        Source source
) {
    /**
     * Source discriminator for creating a CV document.
     */
    @Schema(description = "Thông tin nguồn tạo CV (kind = 'template' hoặc 'content')")
    public record Source(
            @Schema(description = "Loại nguồn tạo CV: 'template' hoặc 'content'", example = "template")
            String kind,

            @Schema(description = "Mã template (bắt buộc với kind='template')", example = "modern-1")
            String templateId,

            @Schema(description = "Ngôn ngữ template (vi, en, ja, zh)", example = "vi")
            String locale,

            @Schema(description = "Phiên bản schema Tiptap (hiện tại hỗ trợ 1)", example = "1")
            Integer schemaVersion,

            @Schema(description = "Cây JSON Tiptap khi kind='content'")
            JsonNode content
    ) {
    }
}
