package com.searchjob.application.interfaceadapter.controller.rest.dto;

import com.searchjob.application.domain.ApplicationStatus;
import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import com.searchjob.application.usecase.model.Commands;

public final class Requests {
    private Requests() {}
    public record Submit(@Schema(description="ID tin tuyển dụng đang nhận ứng tuyển") @NotNull UUID jobId, @Schema(description="ID CV thuộc ứng viên, lấy từ Profile service") @NotNull UUID resumeId, @Schema(description="Thư ứng tuyển, tối đa 10000 ký tự", example="Tôi mong muốn ứng tuyển vị trí này.") @Size(max = 10000) String coverLetter) {
        public Commands.Submit toCommand() { return new Commands.Submit(jobId, resumeId, coverLetter); }
    }
    public record Withdraw(@Schema(description="Version hiện tại lấy từ API chi tiết, dùng chống cập nhật đồng thời", example="0") @NotNull @PositiveOrZero Long version, @Schema(description="Lý do rút hồ sơ, tối đa 2000 ký tự", example="Tôi đã nhận công việc khác.") @Size(max = 2000) String reason) {
        public Commands.Withdraw toCommand() { return new Commands.Withdraw(version, reason); }
    }
    public record UpdateStatus(@Schema(description="Trạng thái đích hợp lệ theo luồng xử lý", example="reviewing") @NotNull ApplicationStatus status, @Schema(description="Version hiện tại lấy từ API chi tiết, dùng chống cập nhật đồng thời", example="0") @NotNull @PositiveOrZero Long version,
                               @Schema(description="Ghi chú của nhà tuyển dụng, tối đa 2000 ký tự", example="Chuyển hồ sơ sang bước xem xét.") @Size(max = 2000) String note,
                               @Schema(description="Explicit confirmation of the interview waiver; only for offered", defaultValue="false") Boolean directHireConfirmed,
                               @Schema(description="Mandatory reason when bypassing the interview", maxLength=1000) @Size(max=1000) String directHireReason) {
        public Commands.UpdateStatus toCommand() { return new Commands.UpdateStatus(status, version, note, Boolean.TRUE.equals(directHireConfirmed), directHireReason); }
    }
}
