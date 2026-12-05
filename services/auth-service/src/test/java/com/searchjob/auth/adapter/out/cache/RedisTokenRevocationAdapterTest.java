package com.searchjob.auth.adapter.out.cache;

import com.searchjob.auth.domain.exception.AuthSecurityStateUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisTokenRevocationAdapterTest {

    @Test
    void shouldFailLogoutRevocation_whenRedisClientIsUnavailable() {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        RedisTokenRevocationAdapter adapter = new RedisTokenRevocationAdapter(provider);

        assertThatThrownBy(() -> adapter.blacklistToken("token-id", 900))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    void shouldFailLogoutRevocation_whenRedisWriteFails() {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOperations = mock(ValueOperations.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        doThrow(new IllegalStateException("Redis unavailable"))
                .when(valueOperations).set(eq("blacklist:token:token-id"), eq("revoked"), any());
        RedisTokenRevocationAdapter adapter = new RedisTokenRevocationAdapter(provider);

        assertThatThrownBy(() -> adapter.blacklistToken("token-id", 900))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }
}
