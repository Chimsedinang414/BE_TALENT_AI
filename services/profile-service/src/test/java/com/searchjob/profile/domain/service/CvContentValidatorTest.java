package com.searchjob.profile.domain.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.model.cv.CvContentCopySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CvContentValidatorTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    @DisplayName("All 6 seed templates in cv-editor-template-seeds.json should pass CvContentValidator")
    @SuppressWarnings("unchecked")
    void should_validate_all_six_seed_templates() throws IOException {
        Map<String, Object> bundle = loadSeedBundle();
        assertThat(bundle.get("schemaVersion")).isEqualTo(1);

        Map<String, Object> seeds = (Map<String, Object>) bundle.get("seeds");
        assertThat(seeds).containsKeys("modern-1", "modern-2", "modern-3", "modern-4", "modern-5", "modern-6");

        for (Map.Entry<String, Object> entry : seeds.entrySet()) {
            Map<String, Object> seedDoc = (Map<String, Object>) entry.getValue();
            List<String> assets = CvContentValidator.validateAndExtractAssetIds(1, seedDoc);
            assertThat(assets).isEmpty();
        }
    }

    @Test
    @DisplayName("Should extract avatarAssetIds and preserve decimal frame coordinates")
    @SuppressWarnings("unchecked")
    void should_extract_avatar_asset_ids_and_validate_decimal_frame() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-1"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        Map<String, Object> avatar = (Map<String, Object>) ((List<Object>) columns.get(0).get("content")).get(0);
        Map<String, Object> attrs = (Map<String, Object>) avatar.get("attrs");
        attrs.put("assetId", "asset-avatar-123");
        Map<String, Object> frame = (Map<String, Object>) attrs.get("frame");
        frame.put("widthPercent", 65.5);
        frame.put("scale", 1.75);
        frame.put("positionX", 33.33);
        frame.put("positionY", 66.67);

        List<String> assetIds = CvContentValidator.validateAndExtractAssetIds(1, doc);
        assertThat(assetIds).containsExactly("asset-avatar-123");
    }

    @Test
    @DisplayName("Should reject unsupported schemaVersion")
    void should_reject_unsupported_schema_version() throws IOException {
        Map<String, Object> doc = loadSeedDoc("modern-2");
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(2, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("schemaVersion");
    }

    @Test
    @DisplayName("Should reject duplicate cv* node UUIDs")
    @SuppressWarnings("unchecked")
    void should_reject_duplicate_cv_node_uuids() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        Map<String, Object> col = columns.get(0);
        String colId = (String) ((Map<String, Object>) col.get("attrs")).get("id");
        Map<String, Object> header = (Map<String, Object>) ((List<Object>) col.get("content")).get(0);
        ((Map<String, Object>) header.get("attrs")).put("id", colId);

        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("Duplicate cv* node UUID");
    }

    @Test
    @DisplayName("Should reject invalid column layout combinations")
    @SuppressWarnings("unchecked")
    void should_reject_invalid_column_layout_combination() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-1"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        columns.remove(1);

        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("Columns must be");
    }

    @Test
    @DisplayName("Should reject missing basics section or basics with multiple items")
    @SuppressWarnings("unchecked")
    void should_reject_basics_with_wrong_item_count() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        List<Map<String, Object>> children = (List<Map<String, Object>>) columns.get(0).get("content");
        Map<String, Object> basicsSection = children.stream()
                .filter(n -> "cvSection".equals(n.get("type")))
                .filter(n -> "basics".equals(((Map<String, Object>) n.get("attrs")).get("kind")))
                .findFirst()
                .orElseThrow();
        List<Object> sectionChildren = (List<Object>) basicsSection.get("content");
        sectionChildren.remove(1); // 0 items

        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("basics");
    }

    @Test
    @DisplayName("Should reject missing required field key in cvItem")
    @SuppressWarnings("unchecked")
    void should_reject_missing_required_item_field_key() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        List<Map<String, Object>> children = (List<Map<String, Object>>) columns.get(0).get("content");
        Map<String, Object> expSection = children.stream()
                .filter(n -> "cvSection".equals(n.get("type")))
                .filter(n -> "experience".equals(((Map<String, Object>) n.get("attrs")).get("kind")))
                .findFirst()
                .orElseThrow();
        Map<String, Object> firstItem = (Map<String, Object>) ((List<Object>) expSection.get("content")).get(1);
        List<Object> fields = (List<Object>) firstItem.get("content");
        fields.remove(0); // remove timeStart

        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("Missing required field keys");
    }

    @Test
    @DisplayName("Should reject multiple cvAvatar nodes")
    @SuppressWarnings("unchecked")
    void should_reject_multiple_avatars() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-1"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        List<Object> leftChildren = (List<Object>) columns.get(0).get("content");
        Map<String, Object> secondAvatar = new LinkedHashMap<>();
        secondAvatar.put("type", "cvAvatar");
        secondAvatar.put("attrs", Map.of("id", UUID.randomUUID().toString()));
        leftChildren.add(secondAvatar);

        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("at most one 'cvAvatar'");
    }

    @Test
    @DisplayName("Should reject duplicate non-custom section kinds while allowing multiple custom sections")
    @SuppressWarnings("unchecked")
    void should_enforce_section_kind_uniqueness_except_custom() throws IOException {
        Map<String, Object> doc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-5"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) doc.get("content");
        List<Object> rightChildren = (List<Object>) columns.get(1).get("content");

        // Adding a second custom section should succeed
        rightChildren.add(customSection("Thông tin thêm 2"));
        CvContentValidator.validateAndExtractAssetIds(1, doc);

        // Adding a second summary section should fail
        rightChildren.add(sectionOfKind("summary", "Summary 2"));
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, doc))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("Duplicate section kind");
    }

    @Test
    @DisplayName("Should reject disallowed Tiptap nodes, raw script tags, event handlers, and javascript URLs")
    @SuppressWarnings("unchecked")
    void should_reject_xss_and_disallowed_nodes_and_marks() throws IOException {
        Map<String, Object> badHrefDoc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        Map<String, Object> firstText = findFirstTextNode(badHrefDoc);
        firstText.put("marks", List.of(Map.of("type", "link", "attrs", Map.of("href", "java\tscript:alert(1)"))));
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, badHrefDoc))
                .isInstanceOf(CvValidationException.class);

        Map<String, Object> scriptDoc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        findFirstTextNode(scriptDoc).put("text", "<script>alert(1)</script>");
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, scriptDoc))
                .isInstanceOf(CvValidationException.class);

        Map<String, Object> eventAttrDoc = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        Map<String, Object> textWithEvent = findFirstTextNode(eventAttrDoc);
        textWithEvent.put("marks", List.of(Map.of("type", "bold", "attrs", Map.of("onclick", "alert(1)"))));
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, eventAttrDoc))
                .isInstanceOf(CvValidationException.class);
    }

    @Test
    @DisplayName("Should reject out-of-range design, layout, and avatar frame values")
    @SuppressWarnings("unchecked")
    void should_reject_out_of_range_design_layout_and_frame() throws IOException {
        Map<String, Object> badFont = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-1"));
        ((Map<String, Object>) ((Map<String, Object>) badFont.get("attrs")).get("design")).put("fontFamily", "Comic Sans");
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, badFont))
                .isInstanceOf(CvValidationException.class);

        Map<String, Object> badLayout = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-1"));
        ((Map<String, Object>) ((Map<String, Object>) badLayout.get("attrs")).get("layout")).put("leftWidthPercent", 80);
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, badLayout))
                .isInstanceOf(CvValidationException.class);

        Map<String, Object> badAvatar = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-1"));
        List<Map<String, Object>> cols = (List<Map<String, Object>>) badAvatar.get("content");
        Map<String, Object> avatar = (Map<String, Object>) ((List<Object>) cols.get(0).get("content")).get(0);
        ((Map<String, Object>) ((Map<String, Object>) avatar.get("attrs")).get("frame")).put("scale", 3.5);
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, badAvatar))
                .isInstanceOf(CvValidationException.class);
    }

    @Test
    @DisplayName("Should enforce section, item, depth, and text character limits")
    @SuppressWarnings("unchecked")
    void should_enforce_document_limits() throws IOException {
        Map<String, Object> tooManyChars = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        findFirstTextNode(tooManyChars).put("text", "a".repeat(100_001));
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, tooManyChars))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("Total text characters");

        Map<String, Object> tooManyItems = CvContentCopySupport.deepMutableMap(loadSeedDoc("modern-2"));
        List<Map<String, Object>> cols = (List<Map<String, Object>>) tooManyItems.get("content");
        List<Object> children = (List<Object>) cols.get(0).get("content");
        Map<String, Object> expSection = (Map<String, Object>) children.stream()
                .filter(n -> n instanceof Map<?, ?> m && "cvSection".equals(m.get("type")))
                .filter(n -> "experience".equals(((Map<?, ?>) ((Map<?, ?>) n).get("attrs")).get("kind")))
                .findFirst()
                .orElseThrow();
        List<Object> expContent = (List<Object>) expSection.get("content");
        for (int i = 0; i < 51; i++) {
            expContent.add(fiveFieldItem());
        }
        assertThatThrownBy(() -> CvContentValidator.validateAndExtractAssetIds(1, tooManyItems))
                .isInstanceOf(CvValidationException.class)
                .hasMessageContaining("50 items");
    }

    private static Map<String, Object> customSection(String heading) {
        return sectionOfKind("custom", heading);
    }

    private static Map<String, Object> sectionOfKind(String kind, String heading) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("type", "cvField");
        field.put("attrs", new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString(), "key", "desc")));
        field.put("content", new ArrayList<>(List.of(Map.of("type", "paragraph"))));

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "cvItem");
        item.put("attrs", new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString())));
        item.put("content", new ArrayList<>(List.of(field)));

        Map<String, Object> headingNode = new LinkedHashMap<>();
        headingNode.put("type", "cvSectionHeading");
        headingNode.put("attrs", new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString())));
        headingNode.put("content", new ArrayList<>(List.of(Map.of("type", "text", "text", heading))));

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("type", "cvSection");
        section.put("attrs", new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString(), "kind", kind)));
        section.put("content", new ArrayList<>(List.of(headingNode, item)));
        return section;
    }

    private static Map<String, Object> fiveFieldItem() {
        List<Object> fields = new ArrayList<>();
        for (String key : List.of("timeStart", "timeEnd", "head", "subhead", "desc")) {
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("type", "cvField");
            field.put("attrs", new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString(), "key", key)));
            field.put("content", new ArrayList<>(List.of(Map.of("type", "paragraph"))));
            fields.add(field);
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "cvItem");
        item.put("attrs", new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString())));
        item.put("content", fields);
        return item;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> findFirstTextNode(Map<String, Object> node) {
        if ("text".equals(node.get("type"))) {
            return node;
        }
        Object content = node.get("content");
        if (content instanceof List<?> list) {
            for (Object child : list) {
                if (child instanceof Map<?, ?> childMap) {
                    Map<String, Object> found = findFirstTextNode((Map<String, Object>) childMap);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadSeedDoc(String templateId) throws IOException {
        Map<String, Object> bundle = loadSeedBundle();
        Map<String, Object> seeds = (Map<String, Object>) bundle.get("seeds");
        return (Map<String, Object>) seeds.get(templateId);
    }

    private static Map<String, Object> loadSeedBundle() throws IOException {
        try (InputStream is = CvContentValidatorTest.class.getResourceAsStream("/cv-editor-template-seeds.json")) {
            assertThat(is).isNotNull();
            return OBJECT_MAPPER.readValue(is, new TypeReference<>() {});
        }
    }
}
