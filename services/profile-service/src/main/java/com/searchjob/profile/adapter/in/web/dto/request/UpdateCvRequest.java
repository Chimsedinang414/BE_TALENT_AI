package com.searchjob.profile.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Dữ liệu yêu cầu chỉnh sửa thông tin CV (tiêu đề, trạng thái mặc định)")
public record UpdateCvRequest(
        @Schema(description = "Tiêu đề mới của CV", example = "Senior Java Developer - Nguyen Van A")
        @Size(max = 200, message = "Tiêu đề CV không được vượt quá 200 ký tự")
        String title,

        @Schema(description = "Thiết lập làm CV mặc định khi nộp hồ sơ", example = "true")
        Boolean isDefault
) {}
