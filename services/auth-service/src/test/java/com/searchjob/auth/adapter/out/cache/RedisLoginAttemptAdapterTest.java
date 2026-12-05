package com.searchjob.auth.adapter.out.cache;

import com.searchjob.auth.domain.exception.AuthSecurityStateUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisLoginAttemptAdapterTest {

    private StringRedisTemplate redisTemplate;
    private RedisLoginAttemptAdapter adapter;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        adapter = new RedisLoginAttemptAdapter(redisTemplate);
    }

    @Test
    @DisplayName("isLocked fails closed when Redis throws an exception")
    void shouldFailClosed_whenLockLookupFails() {
        when(redisTemplate.countExistingKeys(anyCollection()))
                .thenThrow(new IllegalStateException("Redis unavailable"));

        assertThatThrownBy(() -> adapter.isLocked("person@example.com", "203.0.113.10"))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    @DisplayName("isLocked fails closed when Redis returns null")
    void shouldFailClosed_whenLockLookupReturnsNull() {
        when(redisTemplate.countExistingKeys(anyCollection())).thenReturn(null);

        assertThatThrownBy(() -> adapter.isLocked("person@example.com", "203.0.113.10"))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    @DisplayName("isLocked checks hashed pair, IP, and account keys without exposing plaintext PII")
    @SuppressWarnings("unchecked")
    void shouldCheckHashedKeys_whenClientIpPresent() {
        when(redisTemplate.countExistingKeys(anyCollection())).thenReturn(0L);

        boolean locked = adapter.isLocked("Person@Example.COM", "203.0.113.10");

        assertThat(locked).isFalse();
        ArgumentCaptor<Collection<String>> keysCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(redisTemplate).countExistingKeys(keysCaptor.capture());
        Collection<String> keys = keysCaptor.getValue();
        assertThat(keys).hasSize(3);
        assertThat(keys).noneMatch(k -> k.contains("person@example.com") || k.contains("203.0.113.10"));
    }

    @Test
    @DisplayName("recordFailedAttempt fails closed when Lua script execution throws")
    @SuppressWarnings("unchecked")
    void shouldFailClosed_whenRecordingFailedAttemptFails() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new IllegalStateException("Redis unavailable"));

        assertThatThrownBy(() -> adapter.recordFailedAttempt("person@example.com", "203.0.113.10"))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    @DisplayName("recordFailedAttempt fails closed when Lua script returns null or negative")
    @SuppressWarnings("unchecked")
    void shouldFailClosed_whenRecordingFailedAttemptReturnsNullOrNegative() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(null);

        assertThatThrownBy(() -> adapter.recordFailedAttempt("person@example.com", "203.0.113.10"))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);

        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(-1L);

        assertThatThrownBy(() -> adapter.recordFailedAttempt("person@example.com", "203.0.113.10"))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    @DisplayName("recordFailedAttempt records pair (5), ip (20), and account (15) thresholds atomically")
    @SuppressWarnings("unchecked")
    void shouldExecuteAtomicScriptAcrossPairIpAndAccountScopes() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(0L);

        adapter.recordFailedAttempt("person@example.com", "203.0.113.10");

        ArgumentCaptor<List<String>> keysCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Object> thresholdCaptor = ArgumentCaptor.forClass(Object.class);
        verify(redisTemplate, times(3)).execute(
                any(RedisScript.class),
                keysCaptor.capture(),
                any(),
                thresholdCaptor.capture(),
                any()
        );

        assertThat(thresholdCaptor.getAllValues()).containsExactly("5", "20", "15");
        for (List<String> pair : keysCaptor.getAllValues()) {
            assertThat(pair).hasSize(2);
            assertThat(pair.get(0)).startsWith("auth:login:attempts:{");
            assertThat(pair.get(1)).startsWith("auth:login:locked:{");
        }
    }

    @Test
    @DisplayName("clearFailedAttempts degrades gracefully (Option A) when Redis throws")
    void shouldFailSoft_whenClearingFailedAttemptsThrows() {
        doThrow(new IllegalStateException("Redis unavailable"))
                .when(redisTemplate).delete(anyCollection());

        assertThatCode(() -> adapter.clearFailedAttempts("person@example.com", "203.0.113.10"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("clearFailedAttempts degrades gracefully (Option A) when Redis returns null")
    void shouldFailSoft_whenClearingFailedAttemptsReturnsNull() {
        when(redisTemplate.delete(anyCollection())).thenReturn(null);

        assertThatCode(() -> adapter.clearFailedAttempts("person@example.com", "203.0.113.10"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("clearFailedAttempts clears pair and account keys without wiping IP spraying counter")
    @SuppressWarnings("unchecked")
    void shouldClearPairAndAccountKeysOnly() {
        when(redisTemplate.delete(anyCollection())).thenReturn(4L);

        adapter.clearFailedAttempts("person@example.com", "203.0.113.10");

        ArgumentCaptor<Collection<String>> keysCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(redisTemplate).delete(keysCaptor.capture());
        Collection<String> cleared = keysCaptor.getValue();
        assertThat(cleared).hasSize(4);
        assertThat(cleared).noneMatch(k -> k.contains("{ip:"));
    }
}
