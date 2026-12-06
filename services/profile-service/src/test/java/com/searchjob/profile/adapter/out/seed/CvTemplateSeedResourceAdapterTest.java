package com.searchjob.profile.adapter.out.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import com.searchjob.profile.domain.service.CvContentValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CvTemplateSeedResourceAdapterTest {

    private CvTemplateSeedResourceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new CvTemplateSeedResourceAdapter(new ObjectMapper());
    }

    @Test
    @DisplayName("Should load catalog with all six CV templates and valid metadata")
    void should_load_catalog_with_all_templates() {
        CvTemplateCatalog catalog = adapter.getCatalog();

        assertThat(catalog.schemaVersion()).isEqualTo(1);
        assertThat(catalog.templates()).hasSize(6);
        assertThat(catalog.templates())
                .extracting(CvTemplateItem::id)
                .containsExactly("modern-1", "modern-2", "modern-3", "modern-4", "modern-5", "modern-6");
        assertThat(catalog.templates()).allSatisfy(item -> {
            assertThat(item.name()).isNotBlank();
            assertThat(item.previewAssetKey()).isNotBlank();
            assertThat(item.supportedLocales()).containsExactlyInAnyOrder("vi", "en", "ja", "zh");
            assertThat(item.defaultDesign()).isNotNull();
        });
    }

    @Test
    @DisplayName("Should find template by id and return empty for unknown or blank id")
    void should_find_template_by_id() {
        assertThat(adapter.findTemplateById("modern-1"))
                .isPresent()
                .get()
                .satisfies(item -> assertThat(item.defaultDesign().fontFamily()).isEqualTo("Inter"));
        assertThat(adapter.findTemplateById("unknown")).isEmpty();
        assertThat(adapter.findTemplateById("  ")).isEmpty();
        assertThat(adapter.findTemplateById(null)).isEmpty();
    }

    @Test
    @DisplayName("Should load valid immutable Tiptap seed content for every catalog template")
    void should_load_valid_immutable_seed_content_for_every_template() {
        CvTemplateCatalog catalog = adapter.getCatalog();

        for (CvTemplateItem item : catalog.templates()) {
            Map<String, Object> seed = adapter.findSeedContent(item.id()).orElseThrow();
            assertThat(CvContentValidator.validateAndExtractAssetIds(catalog.schemaVersion(), seed)).isEmpty();
            assertThatThrownBy(() -> seed.put("tamper", true))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        assertThat(adapter.findSeedContent("does-not-exist")).isEmpty();
    }

    @Test
    @DisplayName("Should return localized section labels for supported locales")
    void should_return_localized_section_labels() {
        Map<String, String> vi = adapter.getSectionLabels("vi");
        Map<String, String> en = adapter.getSectionLabels("en");
        Map<String, String> ja = adapter.getSectionLabels("ja");
        Map<String, String> zh = adapter.getSectionLabels("zh");

        assertThat(vi).containsEntry("basics", "Thông tin liên hệ");
        assertThat(en).containsEntry("basics", "Contact Information");
        assertThat(ja).containsEntry("basics", "連絡先情報");
        assertThat(zh).containsEntry("basics", "联系方式");
        assertThat(adapter.getSectionLabels("fr")).isEmpty();
        assertThat(adapter.getSectionLabels(null)).isEmpty();
    }

    @Test
    @DisplayName("Should throw IllegalStateException when seed resource does not exist")
    void should_throw_when_seed_resource_missing() {
        assertThatThrownBy(() -> new CvTemplateSeedResourceAdapter(
                new ObjectMapper(),
                new ClassPathResource("non-existent-cv-seeds.json")
        )).isInstanceOf(IllegalStateException.class);
    }
}
