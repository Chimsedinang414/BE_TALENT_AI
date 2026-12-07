package com.searchjob.profile.domain.service;

import com.searchjob.profile.domain.model.cv.CvContentCopySupport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure Java domain helper for cloning CV template seeds and duplicating CV trees with fresh UUIDs.
 */
public final class CvTemplateCloneSupport {

    private CvTemplateCloneSupport() {
    }

    /**
     * Deep-clones a seed document, assigns fresh UUIDs to every {@code cv*} node,
     * applies the target locale, and localizes section headings from {@code sectionLabels}.
     */
    public static Map<String, Object> cloneForLocale(
            Map<String, Object> seedContent,
            String templateId,
            String locale,
            Map<String, String> sectionLabels
    ) {
        Map<String, Object> cloned = CvContentCopySupport.deepMutableMap(seedContent);
        Map<String, Object> attrs = ensureMap(cloned, "attrs");
        if (templateId != null && !templateId.isBlank()) {
            attrs.put("templateId", templateId);
        }
        if (locale != null && !locale.isBlank()) {
            attrs.put("locale", locale);
        }

        traverseAndRewrite(cloned, sectionLabels);
        return CvContentCopySupport.deepImmutableMap(cloned);
    }

    /**
     * Deep-clones an existing CV document's content with fresh UUIDs on every {@code cv*} node.
     */
    public static Map<String, Object> cloneWithFreshIds(Map<String, Object> sourceContent) {
        Map<String, Object> cloned = CvContentCopySupport.deepMutableMap(sourceContent);
        traverseAndRewrite(cloned, null);
        return CvContentCopySupport.deepImmutableMap(cloned);
    }

    @SuppressWarnings("unchecked")
    private static void traverseAndRewrite(Map<String, Object> node, Map<String, String> sectionLabels) {
        Object typeObj = node.get("type");
        String type = typeObj instanceof String s ? s : "";

        if (type.startsWith("cv")) {
            Map<String, Object> attrs = ensureMap(node, "attrs");
            attrs.put("id", UUID.randomUUID().toString());
        }

        if ("cvSection".equals(type) && sectionLabels != null && !sectionLabels.isEmpty()) {
            Map<String, Object> attrs = ensureMap(node, "attrs");
            Object kindObj = attrs.get("kind");
            String kind = kindObj instanceof String s ? s : null;
            String localizedHeading = kind == null ? null : sectionLabels.get(kind);
            if (localizedHeading != null && !localizedHeading.isBlank()) {
                updateFirstHeadingText(node, localizedHeading);
            }
        }

        Object contentObj = node.get("content");
        if (contentObj instanceof List<?> children) {
            for (Object child : children) {
                if (child instanceof Map<?, ?> childMap) {
                    traverseAndRewrite((Map<String, Object>) childMap, sectionLabels);
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void updateFirstHeadingText(Map<String, Object> sectionNode, String headingText) {
        Object contentObj = sectionNode.get("content");
        if (!(contentObj instanceof List<?> children) || children.isEmpty()) {
            return;
        }
        Object first = children.get(0);
        if (!(first instanceof Map<?, ?> firstMap)) {
            return;
        }
        Map<String, Object> headingNode = (Map<String, Object>) firstMap;
        if ("cvField".equals(headingNode.get("type"))) {
            Map<String, Object> attrs = ensureMap(headingNode, "attrs");
            if (!"heading".equals(attrs.get("key")) || "custom".equals(attrs.get("labelMode"))) return;
            headingNode.put("content", List.of(Map.of("type", "paragraph",
                    "content", List.of(Map.of("type", "text", "text", headingText)))));
            return;
        }
        if (!"cvSectionHeading".equals(headingNode.get("type"))) {
            return;
        }
        Map<String, Object> textNode = new LinkedHashMap<>();
        textNode.put("type", "text");
        textNode.put("text", headingText);
        List<Object> headingContent = new ArrayList<>(1);
        headingContent.add(textNode);
        headingNode.put("content", headingContent);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> ensureMap(Map<String, Object> parent, String key) {
        Object existing = parent.get(key);
        if (existing instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        Map<String, Object> created = new LinkedHashMap<>();
        parent.put(key, created);
        return created;
    }
}
