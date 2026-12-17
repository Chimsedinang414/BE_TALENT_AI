package com.searchjob.chat.config;

import com.searchjob.chat.adapter.out.messaging.TargetedRedisChatAdapter;
import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.application.service.ChatApplicationService;
import com.searchjob.chat.application.service.ChatDependencies;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.domain.port.out.ApplicationVerificationPort;
import com.searchjob.chat.domain.port.out.ChatBlockRepositoryPort;
import com.searchjob.chat.domain.port.out.ChatRateLimitPort;
import com.searchjob.chat.domain.port.out.CompanyReportPort;
import com.searchjob.chat.domain.port.out.ConversationRepositoryPort;
import com.searchjob.chat.domain.port.out.MessageRepositoryPort;
import com.searchjob.chat.domain.port.out.OfflinePushNotificationPort;
import com.searchjob.chat.domain.port.out.RealtimeChatPort;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;

/**
 * Wires domain use cases, targeted per-node Redis Pub/Sub subscription, timeouts, and OpenAPI metadata.
 */
@Configuration
public class ChatServiceConfig {

    @Bean
    public Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    public RestClient.Builder restClientBuilder(
            @Value("${chat.upstream.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${chat.upstream.read-timeout-ms:5000}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        return RestClient.builder().requestFactory(factory);
    }

    @Bean
    public ChatPolicySettings chatPolicySettings(
            @Value("${chat.retention.active-days:90}") long activeDays,
            @Value("${chat.retention.closed-days:7}") long closedDays,
            @Value("${chat.limits.max-pending-recruiter-messages:3}") int maxPendingMessages,
            @Value("${chat.limits.message-edit-window-minutes:15}") long messageEditWindowMinutes) {
        return new ChatPolicySettings(
                Duration.ofDays(Math.max(1, activeDays)),
                Duration.ofDays(Math.max(0, closedDays)),
                Math.max(1, maxPendingMessages),
                Duration.ofMinutes(Math.max(1, messageEditWindowMinutes)));
    }

    @Bean
    public ConversationUseCase conversationUseCase(
            ConversationRepositoryPort conversations,
            MessageRepositoryPort messages,
            ChatBlockRepositoryPort blocks,
            ApplicationVerificationPort applicationVerifier,
            CompanyReportPort companyReporter,
            RealtimeChatPort realtime,
            OfflinePushNotificationPort offlinePush,
            ChatRateLimitPort rateLimiter,
            ChatPolicySettings policy,
            Clock clock) {
        ChatDependencies dependencies = new ChatDependencies(
                conversations, messages, blocks, applicationVerifier,
                companyReporter, realtime, offlinePush, rateLimiter);
        return new ChatApplicationService(dependencies, policy, clock);
    }

    @Bean
    public RedisMessageListenerContainer chatRedisListenerContainer(
            RedisConnectionFactory connectionFactory,
            TargetedRedisChatAdapter fanoutAdapter) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(fanoutAdapter, new ChannelTopic(fanoutAdapter.localNodeChannel()));
        return container;
    }

    @Bean
    public OpenAPI chatOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("TalentAI Chat Service API")
                        .version("1.0.0")
                        .description("Lightweight 1-on-1 Realtime Chat between Recruiters and Candidates"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
