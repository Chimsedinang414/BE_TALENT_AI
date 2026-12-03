package com.searchjob.notification.config;

import com.searchjob.notification.security.StompJwtAuthenticationInterceptor;
import com.searchjob.notification.security.WebSocketConnectionRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class NotificationWebSocketConfigTest {

    @Test
    void simpleBrokerStartsWithHeartbeatAndTaskSchedulerWithoutBeanConflict() {
        try (AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.setEnvironment(new MockEnvironment()
                    .withProperty("notification.websocket.allowed-origins", "http://localhost:3000"));
            context.register(TestConfig.class);
            context.refresh();
            context.start();

            SimpleBrokerMessageHandler broker = context.getBean(SimpleBrokerMessageHandler.class);
            assertThat(broker.isRunning()).isTrue();
            assertThat(broker.getTaskScheduler()).isNotNull();
            assertThat(broker.getHeartbeatValue()).containsExactly(10000L, 10000L);
            assertThat(context.getBean(WebSocketConnectionRegistry.class)).isNotNull();
        }
    }

    @Configuration
    @Import({NotificationWebSocketConfig.class, WebSocketConnectionRegistry.class})
    static class TestConfig {
        @Bean
        StompJwtAuthenticationInterceptor stompJwtAuthenticationInterceptor() {
            return mock(StompJwtAuthenticationInterceptor.class);
        }

        @Bean
        StringRedisTemplate stringRedisTemplate() {
            return mock(StringRedisTemplate.class);
        }
    }
}
