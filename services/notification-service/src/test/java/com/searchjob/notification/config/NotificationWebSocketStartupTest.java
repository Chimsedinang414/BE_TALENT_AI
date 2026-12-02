package com.searchjob.notification.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.adapter.in.web.RedisNotificationFanout;
import com.searchjob.notification.security.JwtAuthenticationFilter;
import com.searchjob.notification.security.StompJwtAuthenticationInterceptor;
import com.searchjob.notification.security.WebSocketConnectionRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.scheduling.TaskScheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class NotificationWebSocketStartupTest {
    @Test
    void brokerAndRevocationRegistryStartWithoutCircularSchedulerDependency() {
        new WebApplicationContextRunner()
                .withPropertyValues("notification.websocket.allowed-origins=http://localhost:3100")
                .withUserConfiguration(NotificationSchedulingConfig.class,
                        NotificationWebSocketConfig.class, WebSocketConnectionRegistry.class,
                        StompJwtAuthenticationInterceptor.class, FanoutConfig.class)
                .withBean(JwtAuthenticationFilter.class, () -> mock(JwtAuthenticationFilter.class))
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("notificationTaskScheduler")).isInstanceOf(TaskScheduler.class);
                    assertThat(context.getBean(WebSocketConnectionRegistry.class)).isNotNull();
                    assertThat(context.getBean(RedisNotificationFanout.class)).isNotNull();
                    assertThat(context.getBean(SimpleBrokerMessageHandler.class).isRunning()).isTrue();
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class FanoutConfig {
        @Bean
        RedisNotificationFanout fanout(ObjectMapper mapper, SimpMessagingTemplate messaging) {
            return new RedisNotificationFanout(mapper, messaging);
        }
    }
}
