package com.searchjob.chat.adapter.in.ws;

import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.TypingPayload;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.domain.port.in.ConversationUseCase.TypingCommand;
import com.searchjob.chat.security.ChatWebSocketRegistry;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.security.Principal;

/**
 * STOMP inbound controller for ephemeral typing indicators (0 database writes, 0 Redis persistence).
 */
@Controller
public class ChatStompController {

    private final ConversationUseCase chatUseCase;
    private final ChatWebSocketRegistry registry;

    public ChatStompController(ConversationUseCase chatUseCase, ChatWebSocketRegistry registry) {
        this.chatUseCase = chatUseCase;
        this.registry = registry;
    }

    @MessageMapping("/chat.typing")
    public void onTyping(
            @Payload TypingPayload payload,
            Principal principal,
            @Header("simpSessionId") String sessionId) {
        if (principal == null || payload == null || payload.conversationId() == null || payload.conversationId().isBlank()) {
            return;
        }
        if (!registry.allowTypingFrame(sessionId)) {
            return;
        }
        try {
            chatUseCase.dispatchTypingIndicator(
                    new TypingCommand(principal.getName(), payload.conversationId().trim(), payload.isTyping()));
        } catch (RuntimeException ignored) {
            // Ignore malformed or closed-conversation typing frames silently to protect socket stability.
        }
    }
}
