package com.searchjob.company.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Thông tin ngành nghề và thống kê")
public record IndustryResponse(
        @Schema(description = "ID ngành nghề", example = "1")
        Long id,

        @Schema(description = "Tên ngành nghề", example = "Công nghệ thông tin")
        String name,

        @Schema(description = "Mô tả ngành nghề", example = "Phần mềm, hệ thống, viễn thông")
        String description,

        @Schema(description = "Số lượng công ty thuộc ngành nghề này", example = "25")
        Long companyCount
) {
    public IndustryResponse(Long id, String name, String description) {
        this(id, name, description, 0L);
    }
}
