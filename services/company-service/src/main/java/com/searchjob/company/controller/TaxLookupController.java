package com.searchjob.company.controller;

import com.searchjob.company.dto.response.ApiResponse;
import com.searchjob.company.dto.response.BusinessTaxInfoResponse;
import com.searchjob.company.dto.response.ErrorResponse;
import com.searchjob.company.dto.response.HouseholdBusinessResponse;
import com.searchjob.company.dto.response.TaxIndustryInfo;
import com.searchjob.company.service.CassoTaxLookupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tax-lookup")
@Tag(name = "Tax & Business Verification Lookup", description = "Endpoints tra cứu mã số thuế (MST) doanh nghiệp, chi nhánh, hộ kinh doanh và ngành nghề qua Casso IDKit")
public class TaxLookupController {

    private final CassoTaxLookupService taxLookupService;

    public TaxLookupController(CassoTaxLookupService taxLookupService) {
        this.taxLookupService = taxLookupService;
    }

    @GetMapping("/{taxCode}")
    @Operation(
            summary = "Tra cứu thông tin doanh nghiệp theo mã số thuế (MST)",
            description = "Hỗ trợ MST doanh nghiệp 10 số hoặc MST chi nhánh 13 số (ví dụ: 0101234567 hoặc 0101234567-001). Trả về tên, địa chỉ, cơ quan thuế quản lý và trạng thái hoạt động."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Tra cứu thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Định dạng MST không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy doanh nghiệp với MST này",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<BusinessTaxInfoResponse> lookupBusiness(
            @Parameter(description = "Mã số thuế doanh nghiệp (10 số) hoặc chi nhánh (13 số)", example = "0101234567")
            @PathVariable String taxCode) {
        return ApiResponse.success(taxLookupService.lookupBusiness(taxCode));
    }

    @GetMapping("/{taxCode}/industries")
    @Operation(
            summary = "Tra cứu danh sách ngành nghề kinh doanh đã đăng ký của doanh nghiệp theo MST",
            description = "Trả về danh sách các mã ngành cấp 4 (VSIC) và tên ngành nghề đã đăng ký của công ty"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy danh sách ngành nghề thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Mã số thuế không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<List<TaxIndustryInfo>> lookupBusinessIndustries(
            @Parameter(description = "Mã số thuế doanh nghiệp", example = "0101234567")
            @PathVariable String taxCode) {
        return ApiResponse.success(taxLookupService.lookupBusinessIndustries(taxCode));
    }

    @GetMapping("/household-business/{code}")
    @Operation(
            summary = "Tra cứu thông tin Hộ kinh doanh cá thể",
            description = "Tra cứu tên hộ kinh doanh, chủ hộ, địa chỉ và cơ quan thuế quản lý"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Tra cứu thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Mã số hộ kinh doanh không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<HouseholdBusinessResponse> lookupHouseholdBusiness(
            @Parameter(description = "Mã số thuế hoặc mã hộ kinh doanh", example = "8012345678")
            @PathVariable String code) {
        return ApiResponse.success(taxLookupService.lookupHouseholdBusiness(code));
    }
}
