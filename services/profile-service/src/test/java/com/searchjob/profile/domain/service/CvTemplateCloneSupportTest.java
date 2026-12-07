package com.searchjob.profile.domain.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CvTemplateCloneSupportTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    @DisplayName("Should deep-clone seed with fresh UUIDs and localized section headings across all locales")
    @SuppressWarnings("unchecked")
    void should_clone_with_fresh_uuids_and_localized_headings() throws IOException {
        Map<String, Object> bundle;
        try (InputStream is = getClass().getResourceAsStream("/cv-editor-template-seeds.json")) {
            bundle = OBJECT_MAPPER.readValue(is, new TypeReference<>() {});
        }
        Map<String, Map<String, String>> sectionLabels =
                (Map<String, Map<String, String>>) bundle.get("sectionLabels");
        Map<String, Object> seed = (Map<String, Object>) ((Map<String, Object>) bundle.get("seeds")).get("modern-1");

        Set<String> originalIds = collectCvNodeIds(seed);
        assertThat(originalIds).isNotEmpty();

        for (String locale : List.of("vi", "en", "ja", "zh")) {
            Map<String, Object> cloned = CvTemplateCloneSupport.cloneForLocale(
                    seed, "modern-1", locale, sectionLabels.get(locale));

            CvContentValidator.validateAndExtractAssetIds(1, cloned);
            Map<String, Object> attrs = (Map<String, Object>) cloned.get("attrs");
            assertThat(attrs.get("locale")).isEqualTo(locale);
            assertThat(attrs.get("templateId")).isEqualTo("modern-1");

            Set<String> clonedIds = collectCvNodeIds(cloned);
            assertThat(clonedIds).hasSameSizeAs(originalIds);
            assertThat(clonedIds).doesNotContainAnyElementsOf(originalIds);

            String expectedBasicsHeading = sectionLabels.get(locale).get("basics");
            assertThat(findSectionHeadingText(cloned, "basics")).isEqualTo(expectedBasicsHeading);
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<String> collectCvNodeIds(Map<String, Object> node) {
        Set<String> ids = new HashSet<>();
        Object type = node.get("type");
        if (type instanceof String s && s.startsWith("cv")) {
            Map<String, Object> attrs = (Map<String, Object>) node.get("attrs");
            ids.add((String) attrs.get("id"));
        }
        Object content = node.get("content");
        if (content instanceof List<?> children) {
            for (Object child : children) {
                if (child instanceof Map<?, ?> childMap) {
                    ids.addAll(collectCvNodeIds((Map<String, Object>) childMap));
                }
            }
        }
        return ids;
    }

    @SuppressWarnings("unchecked")
    private static String findSectionHeadingText(Map<String, Object> node, String kind) {
        if ("cvSection".equals(node.get("type"))) {
            Map<String, Object> attrs = (Map<String, Object>) node.get("attrs");
            if (kind.equals(attrs.get("kind"))) {
                List<Map<String, Object>> children = (List<Map<String, Object>>) node.get("content");
                Map<String, Object> heading = children.get(0);
                List<Map<String, Object>> textNodes = (List<Map<String, Object>>) heading.get("content");
                Map<String, Object> firstText = textNodes.get(0);
                if ("paragraph".equals(firstText.get("type"))) {
                    firstText = ((List<Map<String, Object>>) firstText.get("content")).get(0);
                }
                return (String) firstText.get("text");
            }
        }
        Object content = node.get("content");
        if (content instanceof List<?> children) {
            for (Object child : children) {
                if (child instanceof Map<?, ?> childMap) {
                    String found = findSectionHeadingText((Map<String, Object>) childMap, kind);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }
}
