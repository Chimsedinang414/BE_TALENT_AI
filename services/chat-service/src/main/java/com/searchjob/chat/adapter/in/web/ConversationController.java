package com.searchjob.chat.adapter.in.web;

import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.ConversationPageResponse;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.ConversationResponse;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.EditMessageRequest;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.MarkReadRequest;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.MessagePageResponse;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.MessageResponse;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.ReportConversationRequest;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.ReportConversationResponse;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.SendMessageRequest;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.StartConversationRequest;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.StartConversationResponse;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.UnreadCountResponse;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.domain.port.in.ConversationUseCase.DeleteMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.EditMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.ListConversationsQuery;
import com.searchjob.chat.domain.port.in.ConversationUseCase.ListMessagesQuery;
import com.searchjob.chat.domain.port.in.ConversationUseCase.MarkReadCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.ReportRecruiterCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.SendMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.StartConversationCommand;
import com.searchjob.chat.security.ChatPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST adapter exposing 1-on-1 recruiter-candidate conversation endpoints.
 */
@RestController
@RequestMapping("/api/v1/conversations")
@Validated
@Tag(name = "Chat", description = "Hệ thống tin nhắn 1-1 giữa Nhà tuyển dụng và Ứng viên")
@SecurityRequirement(name = "bearerAuth")
public class ConversationController {

    private final ConversationUseCase chatUseCase;

    public ConversationController(ConversationUseCase chatUseCase) {
        this.chatUseCase = chatUseCase;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Gửi tin theo đơn ứng tuyển, dùng chung một hội thoại cho mỗi cặp doanh nghiệp và ứng viên")
    public StartConversationResponse startConversation(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String bearerToken,
            @Valid @RequestBody StartConversationRequest request) {
        var result = chatUseCase.startConversation(new StartConversationCommand(
                principal.userId(),
                principal.isRecruiter(),
                bearerToken,
                request.applicationId(),
                request.clientMessageId(),
                request.content(),
                MDC.get("correlationId")));
        return StartConversationResponse.from(result, principal.userId());
    }

    @GetMapping
    @Operation(summary = "Lấy danh sách hộp thư hội thoại phân trang theo cursor")
    public ConversationPageResponse listConversations(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
        var page = chatUseCase.listConversations(new ListConversationsQuery(principal.userId(), cursor, limit));
        return ConversationPageResponse.from(page, principal.userId());
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Lấy tổng số hội thoại và tin nhắn chưa đọc")
    public UnreadCountResponse getUnreadCount(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal) {
        return UnreadCountResponse.from(chatUseCase.getUnreadSummary(principal.userId()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Lấy chi tiết một hội thoại")
    public ConversationResponse getConversation(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id) {
        return ConversationResponse.from(chatUseCase.getConversation(principal.userId(), id), principal.userId());
    }

    @GetMapping("/{id}/messages")
    @Operation(summary = "Tải lịch sử tin nhắn (before) hoặc đồng bộ bù tin khi mất mạng (after)")
    public MessagePageResponse listMessages(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id,
            @RequestParam(required = false) String before,
            @RequestParam(required = false) String after,
            @RequestParam(defaultValue = "30") @Min(1) @Max(100) int limit) {
        var page = chatUseCase.listMessages(new ListMessagesQuery(principal.userId(), id, before, after, limit));
        return MessagePageResponse.from(page);
    }

    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Gửi tin nhắn văn bản trong hội thoại")
    public MessageResponse sendMessage(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id,
            @Valid @RequestBody SendMessageRequest request) {
        ChatMessage saved = chatUseCase.sendMessage(new SendMessageCommand(
                principal.userId(), id, request.clientMessageId(), request.content()));
        return MessageResponse.from(saved);
    }

    @PatchMapping("/{id}/messages/{messageId}")
    @Operation(summary = "Chỉnh sửa tin nhắn văn bản của chính mình trong thời hạn cho phép (gắn cờ edited)")
    public MessageResponse editMessage(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id,
            @PathVariable String messageId,
            @Valid @RequestBody EditMessageRequest request) {
        ChatMessage updated = chatUseCase.editMessage(new EditMessageCommand(
                principal.userId(), id, messageId, request.content()));
        return MessageResponse.from(updated);
    }

    @DeleteMapping("/{id}/messages/{messageId}")
    @Operation(summary = "Thu hồi (gỡ) tin nhắn văn bản của chính mình cho cả hai bên")
    public MessageResponse deleteMessage(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id,
            @PathVariable String messageId) {
        ChatMessage deleted = chatUseCase.deleteMessage(new DeleteMessageCommand(
                principal.userId(), id, messageId));
        return MessageResponse.from(deleted);
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Đánh dấu đã xem tới mốc tin nhắn (Watermark Read Receipt)")
    public ConversationResponse markRead(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id,
            @Valid @RequestBody MarkReadRequest request) {
        var updated = chatUseCase.markRead(new MarkReadCommand(principal.userId(), id, request.lastReadMessageId()));
        return ConversationResponse.from(updated, principal.userId());
    }

    @PostMapping("/{id}/block")
    @Operation(summary = "Ứng viên chặn nhà tuyển dụng")
    public ConversationResponse blockRecruiter(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id) {
        return ConversationResponse.from(chatUseCase.blockRecruiter(principal.userId(), id), principal.userId());
    }

    @DeleteMapping("/{id}/block")
    @Operation(summary = "Ứng viên bỏ chặn nhà tuyển dụng")
    public ConversationResponse unblockRecruiter(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @PathVariable String id) {
        return ConversationResponse.from(chatUseCase.unblockRecruiter(principal.userId(), id), principal.userId());
    }

    @PostMapping("/{id}/report")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ứng viên báo cáo nhà tuyển dụng (tự động chặn & không lộ nội dung chat cho Admin)")
    public ReportConversationResponse reportRecruiter(
            @Parameter(hidden = true) @AuthenticationPrincipal ChatPrincipal principal,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String bearerToken,
            @PathVariable String id,
            @Valid @RequestBody ReportConversationRequest request) {
        var result = chatUseCase.reportRecruiter(new ReportRecruiterCommand(
                principal.userId(),
                bearerToken,
                id,
                request.reason(),
                request.description(),
                MDC.get("correlationId")));
        return ReportConversationResponse.from(result);
    }
}
