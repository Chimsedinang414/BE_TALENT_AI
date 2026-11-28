package com.searchjob.company.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Request tạo mới hoặc cập nhật ngành nghề kinh doanh")
public record IndustryUpsertRequest(
        @Schema(description = "Tên ngành nghề", example = "Công nghệ thông tin")
        @NotBlank(message = "Tên ngành nghề không được để trống")
        @Size(max = 255, message = "Tên ngành nghề tối đa 255 ký tự")
        String name,

        @Schema(description = "Mô tả chi tiết ngành nghề", example = "Phát triển phần mềm, ứng dụng di động, giải pháp AI")
        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự")
        String description
) {}
