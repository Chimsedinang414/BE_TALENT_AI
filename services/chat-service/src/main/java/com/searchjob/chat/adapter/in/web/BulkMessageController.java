package com.searchjob.chat.adapter.in.web;

import com.searchjob.chat.domain.port.in.BulkMessageUseCase;
import com.searchjob.chat.security.ChatPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/conversations")
@Tag(name = "Chat")
@SecurityRequirement(name = "bearerAuth")
public class BulkMessageController {
    private final BulkMessageUseCase messages;

    public BulkMessageController(BulkMessageUseCase messages) {
        this.messages = messages;
    }

    public record BulkMessageRequest(
            @NotNull @Schema(description = "UUID duy nhất của đợt gửi. Giữ nguyên khi thử lại do lỗi mạng.")
            UUID clientRequestId,
            @NotNull @Size(min = 1, max = 50) List<@NotNull UUID> applicationIds,
            @NotBlank @Size(max = 2000) @Schema(example = "Chào {{candidateName}}, bạn có quan tâm vị trí này không?")
            String content,
            @Schema(description = "Tin đang tuyển thuộc doanh nghiệp gửi, có thể bỏ qua.") UUID attachedJobId) {}

    @PostMapping("/bulk-messages")
    @Operation(summary = "Gửi tin nhắn riêng cho nhiều ứng viên",
            description = """
                    Nhà tuyển dụng chọn tối đa 50 đơn. Mỗi ứng viên nhận một tin nhắn riêng.
                    Đơn bị từ chối vẫn được liên hệ. Bỏ qua đơn đã rút nếu có đơn khác hợp lệ.
                    HTTP 200 có thể chứa lỗi từng người. SENT nghĩa là đã lưu, chưa chắc đã đọc.
                    totalCandidates chỉ tính ứng viên đã xác minh. Lỗi tra cứu trả về applicationId và không có candidateId.
                    Kết quả được lưu 7 ngày. Gửi lại đúng yêu cầu để lấy kết quả, dùng mã mới cho đợt mới.
                    """)
    @ApiResponse(responseCode = "200", description = "Kết quả từng người nhận", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu hoặc tin đính kèm không hợp lệ")
    @ApiResponse(responseCode = "401", description = "Cần đăng nhập")
    @ApiResponse(responseCode = "403", description = "Không có quyền gửi")
    @ApiResponse(responseCode = "409", description = "Đợt đang gửi hoặc mã đã dùng với dữ liệu khác")
    @ApiResponse(responseCode = "429", description = "Vượt giới hạn số đợt gửi")
    @ApiResponse(responseCode = "503", description = "Chưa thể kiểm tra doanh nghiệp, tin tuyển dụng hoặc hạn mức")
    public BulkMessageUseCase.Result send(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String token,
            @Valid @RequestBody BulkMessageRequest body) {
        return messages.send(new BulkMessageUseCase.Command(principal.userId(), principal.isRecruiter(), token,
                MDC.get("correlationId"), body.clientRequestId().toString(),
                body.applicationIds().stream().map(UUID::toString).toList(), body.content(),
                body.attachedJobId() == null ? null : body.attachedJobId().toString()));
    }
}
