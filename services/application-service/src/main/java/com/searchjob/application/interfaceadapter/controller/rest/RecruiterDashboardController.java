package com.searchjob.application.interfaceadapter.controller.rest;

import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.interfaceadapter.presenter.rest.*;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/recruiter/dashboard")
@Tag(name="Thống kê tuyển dụng")
@PreAuthorize("hasRole('RECRUITER') and (hasAuthority('application:read') or hasAuthority('application:*'))")
@ApiResponses({
    @ApiResponse(responseCode="400", description="period không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="401", description="Thiếu hoặc sai access token", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="403", description="Thiếu role RECRUITER hoặc quyền application:read", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="404", description="Chưa có công ty", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="503", description="Company hoặc Elasticsearch không sẵn sàng", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
})
public class RecruiterDashboardController {
    private final GetRecruiterSummary summary;
    private final GetRecruiterApplicationTrends trends;
    private final RecruiterSummaryPresenter summaryPresenter;
    private final RecruiterTrendsPresenter trendsPresenter;

    public RecruiterDashboardController(GetRecruiterSummary summary, GetRecruiterApplicationTrends trends,
            RecruiterSummaryPresenter summaryPresenter, RecruiterTrendsPresenter trendsPresenter) {
        this.summary = summary; this.trends = trends;
        this.summaryPresenter = summaryPresenter; this.trendsPresenter = trendsPresenter;
    }

    @GetMapping("/summary")
    @Operation(summary="Thống kê hồ sơ toàn công ty", description="Tổng hồ sơ gồm mọi trạng thái, kể cả withdrawn; reviewing/hired/rejected đếm trạng thái hiện tại tương ứng. Không lọc thời gian. Công ty lấy từ JWT qua Company Service; dữ liệu Elasticsearch có độ trễ CDC.")
    public Envelope<RecruiterSummary> summary(@Parameter(hidden=true) @RequestHeader("Authorization") String bearer) {
        return summary.execute(new GetRecruiterSummary.Input(bearer), summaryPresenter);
    }

    @GetMapping("/application-trends")
    @Operation(summary="Số lượt ứng tuyển theo thời gian", description="Lọc theo createdAt, không phụ thuộc trạng thái hiện tại. 1m/2m/3m/6m/1y gồm tháng hiện tại và N-1 tháng trước, đến thời điểm gọi API (cận trên loại trừ). all từ tháng đầu có hồ sơ. Múi giờ Asia/Ho_Chi_Minh. 1m chia theo ngày; các khoảng khác chia theo tháng; mốc trống trả 0. Chỉ dữ liệu công ty của recruiter; có độ trễ CDC.")
    public Envelope<RecruiterTrends> trends(@Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @Parameter(description="Khoảng thống kê; mặc định 6m", schema=@Schema(allowableValues={"1m", "2m", "3m", "6m", "1y", "all"}, defaultValue="6m"))
            @RequestParam(defaultValue="6m") String period) {
        return trends.execute(new GetRecruiterApplicationTrends.Input(bearer, period), trendsPresenter);
    }
}
