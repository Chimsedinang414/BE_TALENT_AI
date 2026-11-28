package com.searchjob.company.adapter.in.web.dto.request;

import com.searchjob.company.domain.model.ReportReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu gửi báo cáo vi phạm tin tuyển dụng hoặc doanh nghiệp")
public record CreateReportRequest(
        @Schema(description = "ID của đối tượng bị báo cáo (ID của Job hoặc Company)", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        @NotBlank(message = "Mã đối tượng báo cáo không được để trống")
        String targetId,

        @Schema(description = "Tên hiển thị của đối tượng (tiêu đề job hoặc tên công ty)", example = "Tuyển dụng Backend Developer")
        @Size(max = 255, message = "Tiêu đề đối tượng tối đa 255 ký tự")
        String targetTitle,

        @Schema(description = "Lý do báo cáo vi phạm", example = "FRAUD")
        @NotNull(message = "Lý do báo cáo không được để trống")
        ReportReason reason,

        @Schema(description = "Mô tả chi tiết hành vi vi phạm", example = "Tin tuyển dụng yêu cầu ứng viên đóng tiền đặt cọc trước khi phỏng vấn")
        @NotBlank(message = "Mô tả vi phạm không được để trống")
        @Size(max = 3000, message = "Mô tả tối đa 3000 ký tự")
        String description,

        @Schema(description = "Đường dẫn liên kết bằng chứng (ảnh chụp, tài liệu)", example = "https://res.cloudinary.com/demo/image/upload/evidence.png")
        @Size(max = 2048, message = "Link bằng chứng tối đa 2048 ký tự")
        String evidenceUrl
) {}
