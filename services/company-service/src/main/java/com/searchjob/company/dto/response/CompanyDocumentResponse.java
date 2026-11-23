package com.searchjob.company.dto.response;

import com.searchjob.company.entity.CompanyDocumentType;
import com.searchjob.company.entity.DocumentVerificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Thông tin chi tiết tài liệu/hồ sơ xác thực doanh nghiệp")
public record CompanyDocumentResponse(
        @Schema(description = "ID tài liệu")
        UUID id,

        @Schema(description = "ID doanh nghiệp sở hữu")
        UUID companyId,

        @Schema(description = "Loại tài liệu pháp lý", example = "BUSINESS_REGISTRATION")
        CompanyDocumentType documentType,

        @Schema(description = "Tên tệp gốc", example = "giay_phep_kinh_doanh.pdf")
        String fileName,

        @Schema(description = "Đường dẫn URL truy cập tài liệu")
        String fileUrl,

        @Schema(description = "Kích thước tệp (bytes)", example = "1048576")
        Long fileSize,

        @Schema(description = "Định dạng MIME", example = "application/pdf")
        String mimeType,

        @Schema(description = "Trạng thái xác thực tài liệu", example = "PENDING")
        DocumentVerificationStatus status,

        @Schema(description = "Lý do từ chối (nếu bị từ chối)")
        String rejectionReason,

        @Schema(description = "Thời gian tải lên")
        Instant uploadedAt,

        @Schema(description = "Thời gian admin phê duyệt/từ chối")
        Instant verifiedAt
) {}
