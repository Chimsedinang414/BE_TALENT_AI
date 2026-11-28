package com.searchjob.notification.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

class JwtAuthenticationFilterTest {

    @Test
    @DisplayName("Should gracefully handle non-base64 secret without throwing DecodingException [Fix H-07]")
    void should_handle_non_base64_secret_without_crashing() {
        // A non-base64 secret string with special characters that would cause Decoders.BASE64.decode() to throw DecodingException
        String nonBase64Secret = "this_is_not_a_valid_base64_string_secret_key_1234567890!@#$%^&*()";

        assertThatCode(() -> new JwtAuthenticationFilter(nonBase64Secret))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Should successfully initialize with valid base64 secret")
    void should_initialize_with_valid_base64_secret() {
        String base64Secret = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";

        assertThatCode(() -> new JwtAuthenticationFilter(base64Secret))
                .doesNotThrowAnyException();
    }
}
