package com.searchjob.profile.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * HTTP request payload for duplicating an existing CV document.
 */
@Schema(description = "Yêu cầu nhân bản tài liệu CV hiện có")
public record DuplicateCvDocumentRequest(
        @Schema(description = "Phiên bản nguồn kỳ vọng (>= 1)", example = "2")
        Integer expectedVersion,

        @Schema(description = "UUID idempotency key từ phía client", example = "550e8400-e29b-41d4-a716-446655440001")
        String clientRequestId,

        @Schema(description = "Tiêu đề CV bản sao (sau trim từ 1 đến 150 ký tự)", example = "Backend Java CV (Copy)")
        String title
) {
}
