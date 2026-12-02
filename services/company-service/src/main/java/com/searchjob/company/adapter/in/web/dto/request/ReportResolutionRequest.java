package com.searchjob.company.adapter.in.web.dto.request;

import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportJobAction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Admin xử lý và cập nhật trạng thái báo cáo người dùng")
public record ReportResolutionRequest(
        @Schema(description = "Trạng thái xử lý mới (INVESTIGATING, RESOLVED, DISMISSED)", example = "RESOLVED")
        @NotNull(message = "Trạng thái xử lý không được để trống")
        ReportStatus status,

        @Schema(description = "Ghi chú kết quả xử lý của ban quản trị", example = "Đã xác minh vi phạm và tiến hành gỡ bỏ tin tuyển dụng")
        @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự")
        String adminNote,

        @Schema(description = "Bắt buộc khi RESOLVED cho JOB: HIDE (ẩn/khóa) hoặc SOFT_DELETE")
        ReportJobAction action,

        @Schema(description = "Lý do xử lý tin, bắt buộc khi có action, từ 5 đến 500 ký tự")
        @Size(max = 500)
        String reason
) {}
