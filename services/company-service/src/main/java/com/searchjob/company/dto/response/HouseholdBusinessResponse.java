package com.searchjob.company.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Thông tin tra cứu hộ kinh doanh cá thể")
public record HouseholdBusinessResponse(
        @Schema(description = "Mã số thuế / mã hộ kinh doanh", example = "8012345678")
        String code,

        @Schema(description = "Tên hộ kinh doanh", example = "HỘ KINH DOANH NGUYỄN VĂN AN")
        String name,

        @Schema(description = "Chủ hộ kinh doanh", example = "Nguyễn Văn An")
        String ownerName,

        @Schema(description = "Địa điểm kinh doanh", example = "Số 12, Phố Huế, Phường Hàng Bài, Quận Hoàn Kiếm, Hà Nội")
        String address,

        @Schema(description = "Cơ quan thuế quản lý", example = "Chi cục Thuế Quận Hoàn Kiếm")
        String taxDepartment,

        @Schema(description = "Trạng thái hoạt động", example = "Đang hoạt động")
        String status,

        @Schema(description = "Có đang hoạt động không", example = "true")
        boolean isActive
) {}
