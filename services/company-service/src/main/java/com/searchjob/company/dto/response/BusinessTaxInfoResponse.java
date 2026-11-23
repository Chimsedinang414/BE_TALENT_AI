package com.searchjob.company.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Thông tin tra cứu mã số thuế doanh nghiệp từ hệ thống xác thực IDKit")
public record BusinessTaxInfoResponse(
        @Schema(description = "Mã số thuế (10 số doanh nghiệp hoặc 13 số chi nhánh)", example = "0101234567")
        String taxCode,

        @Schema(description = "Tên đầy đủ của doanh nghiệp", example = "CÔNG TY CỔ PHẦN CÔNG NGHỆ TALENT AI")
        String name,

        @Schema(description = "Tên quốc tế", example = "TALENT AI TECHNOLOGY JOINT STOCK COMPANY")
        String internationalName,

        @Schema(description = "Tên viết tắt", example = "TALENT AI JSC")
        String shortName,

        @Schema(description = "Địa chỉ trụ sở chính", example = "Tầng 5, Tòa nhà FPT, Phố Duy Tân, Cầu Giấy, Hà Nội")
        String address,

        @Schema(description = "Cơ quan thuế quản lý trực tiếp", example = "Cục Thuế Thành phố Hà Nội")
        String taxDepartment,

        @Schema(description = "Trạng thái hoạt động của doanh nghiệp", example = "Đang hoạt động (đã được cấp GCN ĐKT)")
        String status,

        @Schema(description = "Doanh nghiệp có đang hoạt động hợp pháp hay không", example = "true")
        boolean isActive,

        @Schema(description = "Có phải chi nhánh (MST 13 số) hay không", example = "false")
        boolean isBranch,

        @Schema(description = "Người đại diện theo pháp luật", example = "Nguyễn Văn A")
        String representative,

        @Schema(description = "Ngày cấp phép / thành lập", example = "2021-05-15")
        String foundedDate,

        @Schema(description = "Ngành nghề kinh doanh chính")
        TaxIndustryInfo mainIndustry,

        @Schema(description = "Danh sách ngành nghề kinh doanh đã đăng ký")
        List<TaxIndustryInfo> industries
) {}
