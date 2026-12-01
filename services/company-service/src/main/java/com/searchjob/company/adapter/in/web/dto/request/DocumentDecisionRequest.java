package com.searchjob.company.adapter.in.web.dto.request;

import com.searchjob.company.domain.model.DocumentVerificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Quyết định phê duyệt hoặc từ chối tài liệu xác thực")
public record DocumentDecisionRequest(
        @Schema(description = "Trạng thái phê duyệt (VERIFIED hoặc REJECTED)", example = "VERIFIED")
        @NotNull(message = "Trạng thái quyết định không được để trống")
        DocumentVerificationStatus status,

        @Schema(description = "Lý do từ chối nếu không hợp lệ", example = "Giấy phép đã hết hạn hiệu lực")
        @Size(max = 1000, message = "Lý do từ chối tối đa 1000 ký tự")
        String rejectionReason
) {}
