package com.searchjob.company.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Thông tin ngành nghề đăng ký theo mã số thuế")
public record TaxIndustryInfo(
        @Schema(description = "Mã ngành cấp 4 (VSIC)", example = "6201")
        String code,

        @Schema(description = "Tên ngành kinh tế", example = "Lập trình máy vi tính")
        String name,

        @Schema(description = "Là ngành nghề chính", example = "true")
        boolean isMain
) {}
