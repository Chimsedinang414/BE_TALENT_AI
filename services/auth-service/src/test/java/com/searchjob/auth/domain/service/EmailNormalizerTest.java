package com.searchjob.auth.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class EmailNormalizerTest {

    @Test
    @DisplayName("Should canonicalize emails with Locale.ROOT regardless of JVM default locale")
    void should_canonicalizeUsingRootLocale_when_defaultLocaleIsTurkish() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(EmailNormalizer.canonicalize("  ALICE.SMITH@EXAMPLE.COM  "))
                    .isEqualTo("alice.smith@example.com");
            assertThat(EmailNormalizer.canonicalize("INFO@EXAMPLE.COM"))
                    .isEqualTo("info@example.com");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    @DisplayName("Should return null for null or blank emails")
    void should_returnNull_when_blankOrNull() {
        assertThat(EmailNormalizer.canonicalize(null)).isNull();
        assertThat(EmailNormalizer.canonicalize("   ")).isNull();
    }

    @Test
    @DisplayName("Should mask email local part without exposing full address")
    void should_maskEmailLocalPart() {
        assertThat(EmailNormalizer.mask("Alice@Example.com")).isEqualTo("a***@example.com");
        assertThat(EmailNormalizer.mask("a@example.com")).isEqualTo("*@example.com");
        assertThat(EmailNormalizer.mask("invalid-email")).isEqualTo("***");
        assertThat(EmailNormalizer.mask(null)).isEqualTo("***");
    }
}
