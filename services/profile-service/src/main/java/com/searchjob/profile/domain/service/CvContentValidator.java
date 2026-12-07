package com.searchjob.profile.domain.service;

import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.exception.CvValidationException.FieldError;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Pure Java validator for Tiptap CV document JSON trees, structure, limits, styling bounds, and XSS hygiene.
 */
public final class CvContentValidator {

    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    public static final int MAX_NODE_COUNT = 10_000;
    public static final int MAX_DEPTH = 20;
    public static final int MAX_TEXT_CHARS = 100_000;
    public static final int MAX_SECTIONS = 20;
    public static final int MAX_TOTAL_ITEMS = 200;
    public static final int MAX_ITEMS_PER_SECTION = 50;

    public static final Set<String> ALLOWED_LOCALES = Set.of("vi", "en", "ja", "zh");
    public static final Set<String> ALLOWED_FONTS = Set.of("Inter", "Arial", "Georgia");
    public static final Set<String> ALLOWED_COLUMN_ROLES = Set.of("main", "top", "left", "right");
    public static final Set<String> ALLOWED_SECTION_KINDS = Set.of(
            "basics", "summary", "skills", "languages", "education",
            "experience", "projects", "certificates", "activities", "awards", "custom"
    );

    private static final Set<String> ALLOWED_CONTENT_NODES = Set.of(
            "paragraph", "heading", "bulletList", "orderedList", "listItem",
            "blockquote", "horizontalRule", "hardBreak", "text"
    );
    private static final Set<String> ALLOWED_MARKS = Set.of(
            "bold", "italic", "underline", "strike", "code", "link",
            "textStyle", "highlight", "subscript", "superscript"
    );

    private static final Map<String, Set<String>> REQUIRED_ITEM_FIELDS_BY_KIND = Map.ofEntries(
            Map.entry("basics", Set.of("dateOfBirth", "gender", "phone", "email", "website", "address")),
            Map.entry("summary", Set.of("desc")),
            Map.entry("custom", Set.of("desc")),
            Map.entry("skills", Set.of("head", "desc")),
            Map.entry("languages", Set.of("head", "desc")),
            Map.entry("education", Set.of("timeStart", "timeEnd", "head", "subhead", "desc")),
            Map.entry("experience", Set.of("timeStart", "timeEnd", "head", "subhead", "desc")),
            Map.entry("projects", Set.of("timeStart", "timeEnd", "head", "subhead", "desc")),
            Map.entry("certificates", Set.of("timeStart", "timeEnd", "head", "subhead", "desc")),
            Map.entry("activities", Set.of("timeStart", "timeEnd", "head", "subhead", "desc")),
            Map.entry("awards", Set.of("timeStart", "timeEnd", "head", "subhead", "desc"))
    );

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    );
    private static final Pattern RAW_SCRIPT_OR_TAG_PATTERN = Pattern.compile(
            "(?i)<\\s*/?\\s*(script|iframe|object|embed)\\b"
    );
    private static final Pattern INLINE_HTML_EVENT_PATTERN = Pattern.compile(
            "(?i)<[^>]*\\bon[a-z]+\\s*="
    );
    private static final Pattern EVENT_ATTR_NAME_PATTERN = Pattern.compile("(?i)^on[a-z]+$");

    private CvContentValidator() {
    }

    /**
     * Validates a CV content tree against schemaVersion 1 and extracts referenced avatar asset IDs.
     */
    public static List<String> validateAndExtractAssetIds(int schemaVersion, Map<String, Object> content) {
        if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            throw error("schemaVersion", "Unsupported schemaVersion: " + schemaVersion);
        }
        return validateAndExtractAssetIds(content);
    }

    /**
     * Validates a CV content tree and returns distinct referenced avatar asset IDs in traversal order.
     */
    public static List<String> validateAndExtractAssetIds(Map<String, Object> content) {
        if (content == null || content.isEmpty()) {
            throw error("content", "CV content must not be empty");
        }
        ValidationContext ctx = new ValidationContext();
        validateDocRoot(content, ctx);
        return List.copyOf(ctx.avatarAssetIds);
    }

    private static void validateDocRoot(Map<?, ?> doc, ValidationContext ctx) {
        ctx.enterNode(1, "content");
        if (!"doc".equals(asString(doc.get("type")))) {
            throw error("content.type", "Root node type must be 'doc'");
        }

        Map<?, ?> attrs = requireMap(doc.get("attrs"), "content.attrs");
        validateAttrsMapForSafety(attrs, "content.attrs");

        Object embeddedSchemaVersion = attrs.get("schemaVersion");
        if (embeddedSchemaVersion != null) {
            int sv = requireWholeInt(embeddedSchemaVersion, "content.attrs.schemaVersion");
            if (sv != SUPPORTED_SCHEMA_VERSION) {
                throw error("content.attrs.schemaVersion", "Unsupported schemaVersion: " + sv);
            }
        }

        requireNonBlankString(attrs.get("templateId"), "content.attrs.templateId");
        String locale = requireNonBlankString(attrs.get("locale"), "content.attrs.locale");
        if (!ALLOWED_LOCALES.contains(locale)) {
            throw error("content.attrs.locale", "Unsupported locale: " + locale);
        }

        Map<?, ?> design = requireMap(attrs.get("design"), "content.attrs.design");
        validateDesign(design);

        Map<?, ?> layout = requireMap(attrs.get("layout"), "content.attrs.layout");

        List<?> columns = requireNonEmptyList(doc.get("content"), "content.content");
        Set<String> columnRoles = new LinkedHashSet<>();
        for (int i = 0; i < columns.size(); i++) {
            Map<?, ?> columnNode = requireMap(columns.get(i), "content.content[" + i + "]");
            String role = validateColumn(columnNode, 2, ctx, "content.content[" + i + "]");
            if (!columnRoles.add(role)) {
                throw error("content.content[" + i + "].attrs.role", "Duplicate column role: " + role);
            }
        }

        validateColumnLayoutCombination(columnRoles, layout);

        if (ctx.basicsSectionCount != 1) {
            throw error("content", "Document must contain exactly one 'basics' section");
        }
        if (ctx.avatarCount > 1) {
            throw error("content", "Document may contain at most one 'cvAvatar' node");
        }
    }

    private static void validateDesign(Map<?, ?> design) {
        String fontFamily = requireNonBlankString(design.get("fontFamily"), "content.attrs.design.fontFamily");
        if (!ALLOWED_FONTS.contains(fontFamily)) {
            throw error("content.attrs.design.fontFamily", "Unsupported fontFamily: " + fontFamily);
        }

        int fontSizePx = requireWholeInt(design.get("fontSizePx"), "content.attrs.design.fontSizePx");
        if (fontSizePx < 9 || fontSizePx > 36) {
            throw error("content.attrs.design.fontSizePx", "fontSizePx must be between 9 and 36");
        }

        double lineHeight = requireFiniteNumber(design.get("lineHeight"), "content.attrs.design.lineHeight");
        if (lineHeight < 1.0 || lineHeight > 2.0) {
            throw error("content.attrs.design.lineHeight", "lineHeight must be between 1 and 2");
        }

        int sectionSpacingPx = requireWholeInt(design.get("sectionSpacingPx"), "content.attrs.design.sectionSpacingPx");
        if (sectionSpacingPx < 8 || sectionSpacingPx > 32) {
            throw error("content.attrs.design.sectionSpacingPx", "sectionSpacingPx must be between 8 and 32");
        }

        String accentColor = requireNonBlankString(design.get("accentColor"), "content.attrs.design.accentColor");
        if (!HEX_COLOR_PATTERN.matcher(accentColor).matches()) {
            throw error("content.attrs.design.accentColor", "accentColor must match #RRGGBB");
        }
    }

    private static void validateColumnLayoutCombination(Set<String> roles, Map<?, ?> layout) {
        boolean validSingle = roles.equals(Set.of("main"));
        boolean validTwoCol = roles.equals(Set.of("left", "right"));
        boolean validThreeCol = roles.equals(Set.of("top", "left", "right"));
        if (!validSingle && !validTwoCol && !validThreeCol) {
            throw error("content.content",
                    "Columns must be one of [main], [left, right], or [top, left, right], found: " + roles);
        }

        Object leftWidthRaw = layout.get("leftWidthPercent");
        if (validTwoCol || validThreeCol || leftWidthRaw != null) {
            double leftWidth = requireFiniteNumber(leftWidthRaw, "content.attrs.layout.leftWidthPercent");
            if (leftWidth < 25.0 || leftWidth > 75.0) {
                throw error("content.attrs.layout.leftWidthPercent",
                        "leftWidthPercent must be between 25 and 75");
            }
        }
    }

    private static String validateColumn(Map<?, ?> column, int depth, ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        if (!"cvColumn".equals(asString(column.get("type")))) {
            throw error(path + ".type", "Direct children of doc must be 'cvColumn'");
        }
        Map<?, ?> attrs = requireCvAttrsWithUniqueId(column, ctx, path);
        Object roleRaw = attrs.get("key") != null ? attrs.get("key")
                : attrs.get("role") != null ? attrs.get("role") : attrs.get("column");
        String role = requireNonBlankString(roleRaw, path + ".attrs.role");
        if (!ALLOWED_COLUMN_ROLES.contains(role)) {
            throw error(path + ".attrs.role", "Invalid column role: " + role);
        }

        List<?> children = asOptionalList(column.get("content"), path + ".content");
        for (int i = 0; i < children.size(); i++) {
            Map<?, ?> child = requireMap(children.get(i), path + ".content[" + i + "]");
            String childType = requireNonBlankString(child.get("type"), path + ".content[" + i + "].type");
            String childPath = path + ".content[" + i + "]";
            switch (childType) {
                case "cvHeader" -> validateHeader(child, depth + 1, ctx, childPath);
                case "cvAvatar" -> validateAvatar(child, depth + 1, ctx, childPath);
                case "cvSection" -> validateSection(child, depth + 1, ctx, childPath);
                default -> throw error(childPath + ".type",
                        "cvColumn may only contain cvHeader, cvAvatar, or cvSection, found: " + childType);
            }
        }
        return role;
    }

    private static void validateHeader(Map<?, ?> header, int depth, ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        requireCvAttrsWithUniqueId(header, ctx, path);
        List<?> children = asOptionalList(header.get("content"), path + ".content");
        for (int i = 0; i < children.size(); i++) {
            Map<?, ?> child = requireMap(children.get(i), path + ".content[" + i + "]");
            String childPath = path + ".content[" + i + "]";
            if ("cvField".equals(asString(child.get("type")))) {
                ctx.enterNode(depth + 1, childPath);
                requireCvAttrsWithUniqueId(child, ctx, childPath);
                validateStandardContentChildren(child.get("content"), depth + 1, ctx, childPath + ".content");
            } else {
                validateStandardNode(child, depth + 1, ctx, childPath);
            }
        }
    }

    private static void validateAvatar(Map<?, ?> avatar, int depth, ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        ctx.avatarCount++;
        if (ctx.avatarCount > 1) {
            throw error(path, "Document may contain at most one 'cvAvatar' node");
        }
        Map<?, ?> attrs = requireCvAttrsWithUniqueId(avatar, ctx, path);

        Object assetIdObj = attrs.get("assetId");
        Object avatarAssetIdObj = attrs.get("avatarAssetId");
        String resolvedAssetId = null;
        if (assetIdObj != null) {
            resolvedAssetId = requireNonBlankString(assetIdObj, path + ".attrs.assetId");
        }
        if (avatarAssetIdObj != null) {
            String altAssetId = requireNonBlankString(avatarAssetIdObj, path + ".attrs.avatarAssetId");
            if (resolvedAssetId != null && !resolvedAssetId.equals(altAssetId)) {
                throw error(path + ".attrs.avatarAssetId", "Conflicting assetId and avatarAssetId values");
            }
            resolvedAssetId = altAssetId;
        }
        if (resolvedAssetId != null) {
            validateSafeString(resolvedAssetId, path + ".attrs.assetId");
            ctx.avatarAssetIds.add(resolvedAssetId);
        }

        if (attrs.get("frame") != null) {
            Map<?, ?> frame = requireMap(attrs.get("frame"), path + ".attrs.frame");
            validateAvatarFrame(frame, path + ".attrs.frame");
        } else if (hasAnyFrameKey(attrs)) {
            validateAvatarFrame(attrs, path + ".attrs");
        }
    }

    private static boolean hasAnyFrameKey(Map<?, ?> attrs) {
        return attrs.containsKey("widthPercent")
                || attrs.containsKey("scale")
                || attrs.containsKey("positionX")
                || attrs.containsKey("positionY");
    }

    private static void validateAvatarFrame(Map<?, ?> frame, String path) {
        if (frame.containsKey("widthPercent")) {
            double widthPercent = requireFiniteNumber(frame.get("widthPercent"), path + ".widthPercent");
            if (widthPercent < 40.0 || widthPercent > 100.0) {
                throw error(path + ".widthPercent", "Avatar frame widthPercent must be between 40 and 100");
            }
        }
        if (frame.containsKey("scale")) {
            double scale = requireFiniteNumber(frame.get("scale"), path + ".scale");
            if (scale < 1.0 || scale > 3.0) {
                throw error(path + ".scale", "Avatar frame scale must be between 1 and 3");
            }
        }
        if (frame.containsKey("positionX")) {
            double positionX = requireFiniteNumber(frame.get("positionX"), path + ".positionX");
            if (positionX < 0.0 || positionX > 100.0) {
                throw error(path + ".positionX", "Avatar frame positionX must be between 0 and 100");
            }
        }
        if (frame.containsKey("positionY")) {
            double positionY = requireFiniteNumber(frame.get("positionY"), path + ".positionY");
            if (positionY < 0.0 || positionY > 100.0) {
                throw error(path + ".positionY", "Avatar frame positionY must be between 0 and 100");
            }
        }
    }

    private static void validateSection(Map<?, ?> section, int depth, ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        ctx.sectionCount++;
        if (ctx.sectionCount > MAX_SECTIONS) {
            throw error(path, "Document must not exceed " + MAX_SECTIONS + " sections");
        }

        Map<?, ?> attrs = requireCvAttrsWithUniqueId(section, ctx, path);
        String kind = requireNonBlankString(attrs.get("kind"), path + ".attrs.kind");
        if (!ALLOWED_SECTION_KINDS.contains(kind)) {
            throw error(path + ".attrs.kind", "Invalid section kind: " + kind);
        }
        if (!"custom".equals(kind) && !ctx.seenSectionKinds.add(kind)) {
            throw error(path + ".attrs.kind", "Duplicate section kind: " + kind);
        }
        if ("basics".equals(kind)) {
            ctx.basicsSectionCount++;
        }

        List<?> children = requireNonEmptyList(section.get("content"), path + ".content");
        Map<?, ?> heading = requireMap(children.get(0), path + ".content[0]");
        Map<?, ?> headingAttrs = requireMap(heading.get("attrs"), path + ".content[0].attrs");
        boolean editorHeading = "cvField".equals(asString(heading.get("type"))) && "heading".equals(headingAttrs.get("key"));
        if (!editorHeading && !"cvSectionHeading".equals(asString(heading.get("type")))) {
            throw error(path + ".content[0].type", "First child of cvSection must be 'cvSectionHeading'");
        }
        validateSectionHeading(heading, depth + 1, ctx, path + ".content[0]");

        int itemCount = children.size() - 1;
        if (itemCount > MAX_ITEMS_PER_SECTION) {
            throw error(path + ".content",
                    "Section must not exceed " + MAX_ITEMS_PER_SECTION + " items");
        }
        if ("basics".equals(kind) && itemCount != 1) {
            throw error(path + ".content", "'basics' section must contain exactly 1 cvItem");
        }

        for (int i = 1; i < children.size(); i++) {
            Map<?, ?> item = requireMap(children.get(i), path + ".content[" + i + "]");
            validateItem(item, kind, depth + 1, ctx, path + ".content[" + i + "]");
        }
    }

    private static void validateSectionHeading(Map<?, ?> heading, int depth, ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        requireCvAttrsWithUniqueId(heading, ctx, path);
        validateStandardContentChildren(heading.get("content"), depth, ctx, path + ".content");
    }

    private static void validateItem(Map<?, ?> item, String sectionKind, int depth,
                                     ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        ctx.totalItemCount++;
        if (ctx.totalItemCount > MAX_TOTAL_ITEMS) {
            throw error(path, "Document must not exceed " + MAX_TOTAL_ITEMS + " items");
        }
        if (!"cvItem".equals(asString(item.get("type")))) {
            throw error(path + ".type", "Expected 'cvItem' inside cvSection after heading");
        }
        requireCvAttrsWithUniqueId(item, ctx, path);

        Set<String> requiredKeys = REQUIRED_ITEM_FIELDS_BY_KIND.get(sectionKind);
        List<?> fields = requireNonEmptyList(item.get("content"), path + ".content");
        Set<String> seenKeys = new HashSet<>();

        for (int i = 0; i < fields.size(); i++) {
            Map<?, ?> fieldNode = requireMap(fields.get(i), path + ".content[" + i + "]");
            String fieldPath = path + ".content[" + i + "]";
            ctx.enterNode(depth + 1, fieldPath);
            if (!"cvField".equals(asString(fieldNode.get("type")))) {
                throw error(fieldPath + ".type", "Children of cvItem must be 'cvField'");
            }
            Map<?, ?> fieldAttrs = requireCvAttrsWithUniqueId(fieldNode, ctx, fieldPath);
            Object keyRaw = fieldAttrs.get("key") != null ? fieldAttrs.get("key") : fieldAttrs.get("fieldKey");
            String fieldKey = requireNonBlankString(keyRaw, fieldPath + ".attrs.key");
            if (!requiredKeys.contains(fieldKey)) {
                throw error(fieldPath + ".attrs.key",
                        "Unexpected field key '" + fieldKey + "' for section kind '" + sectionKind + "'");
            }
            if (!seenKeys.add(fieldKey)) {
                throw error(fieldPath + ".attrs.key", "Duplicate field key '" + fieldKey + "' in cvItem");
            }
            validateStandardContentChildren(fieldNode.get("content"), depth + 1, ctx, fieldPath + ".content");
        }

        if (!seenKeys.equals(requiredKeys)) {
            Set<String> missing = new LinkedHashSet<>(requiredKeys);
            missing.removeAll(seenKeys);
            throw error(path + ".content",
                    "Missing required field keys for '" + sectionKind + "': " + missing);
        }
    }

    private static void validateStandardContentChildren(Object contentRaw, int parentDepth,
                                                        ValidationContext ctx, String path) {
        if (contentRaw == null) {
            return;
        }
        List<?> children = asOptionalList(contentRaw, path);
        for (int i = 0; i < children.size(); i++) {
            Map<?, ?> child = requireMap(children.get(i), path + "[" + i + "]");
            validateStandardNode(child, parentDepth + 1, ctx, path + "[" + i + "]");
        }
    }

    private static void validateStandardNode(Map<?, ?> node, int depth, ValidationContext ctx, String path) {
        ctx.enterNode(depth, path);
        String type = requireNonBlankString(node.get("type"), path + ".type");
        if (!ALLOWED_CONTENT_NODES.contains(type)) {
            throw error(path + ".type", "Disallowed Tiptap node type: " + type);
        }

        if (node.get("attrs") != null) {
            Map<?, ?> attrs = requireMap(node.get("attrs"), path + ".attrs");
            validateAttrsMapForSafety(attrs, path + ".attrs");
        }

        if ("text".equals(type)) {
            Object textObj = node.get("text");
            if (!(textObj instanceof String text)) {
                throw error(path + ".text", "Text node must contain string 'text'");
            }
            validateSafeString(text, path + ".text");
            ctx.totalTextChars += text.length();
            if (ctx.totalTextChars > MAX_TEXT_CHARS) {
                throw error(path + ".text", "Total text characters must not exceed " + MAX_TEXT_CHARS);
            }
            if (node.get("marks") != null) {
                List<?> marks = asOptionalList(node.get("marks"), path + ".marks");
                for (int i = 0; i < marks.size(); i++) {
                    Map<?, ?> mark = requireMap(marks.get(i), path + ".marks[" + i + "]");
                    validateMark(mark, path + ".marks[" + i + "]");
                }
            }
            if (node.get("content") != null) {
                throw error(path + ".content", "Text node must not have child content");
            }
            return;
        }

        validateStandardContentChildren(node.get("content"), depth, ctx, path + ".content");
    }

    private static void validateMark(Map<?, ?> mark, String path) {
        String type = requireNonBlankString(mark.get("type"), path + ".type");
        if (!ALLOWED_MARKS.contains(type)) {
            throw error(path + ".type", "Disallowed Tiptap mark type: " + type);
        }
        if (mark.get("attrs") != null) {
            Map<?, ?> attrs = requireMap(mark.get("attrs"), path + ".attrs");
            validateAttrsMapForSafety(attrs, path + ".attrs");
            if ("link".equals(type) && attrs.get("href") != null) {
                String href = requireString(attrs.get("href"), path + ".attrs.href");
                validateSafeLinkHref(href, path + ".attrs.href");
            }
        }
    }

    private static Map<?, ?> requireCvAttrsWithUniqueId(Map<?, ?> node, ValidationContext ctx, String path) {
        Map<?, ?> attrs = requireMap(node.get("attrs"), path + ".attrs");
        validateAttrsMapForSafety(attrs, path + ".attrs");
        String id = requireNonBlankString(attrs.get("id"), path + ".attrs.id");
        if (!UUID_PATTERN.matcher(id).matches()) {
            throw error(path + ".attrs.id", "Node id must be a valid UUID: " + id);
        }
        try {
            UUID.fromString(id);
        } catch (IllegalArgumentException ex) {
            throw error(path + ".attrs.id", "Node id must be a valid UUID: " + id);
        }
        if (!ctx.seenCvIds.add(id)) {
            throw error(path + ".attrs.id", "Duplicate cv* node UUID id: " + id);
        }
        return attrs;
    }

    private static void validateAttrsMapForSafety(Map<?, ?> attrs, String path) {
        for (Map.Entry<?, ?> entry : attrs.entrySet()) {
            String key = entry.getKey() == null ? "" : String.valueOf(entry.getKey());
            if (EVENT_ATTR_NAME_PATTERN.matcher(key).matches()
                    || "dangerouslySetInnerHTML".equalsIgnoreCase(key)
                    || "innerHTML".equalsIgnoreCase(key)) {
                throw error(path + "." + key, "Disallowed attribute name: " + key);
            }
            validateNestedAttrValue(entry.getValue(), path + "." + key);
        }
    }

    private static void validateNestedAttrValue(Object value, String path) {
        if (value instanceof String s) {
            validateSafeString(s, path);
        } else if (value instanceof Map<?, ?> nestedMap) {
            validateAttrsMapForSafety(nestedMap, path);
        } else if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                validateNestedAttrValue(list.get(i), path + "[" + i + "]");
            }
        }
    }

    private static void validateSafeString(String value, String path) {
        if (RAW_SCRIPT_OR_TAG_PATTERN.matcher(value).find()
                || INLINE_HTML_EVENT_PATTERN.matcher(value).find()) {
            throw error(path, "Disallowed raw HTML or script pattern detected");
        }
        String compactLower = stripControlAndWhitespace(value).toLowerCase(Locale.ROOT);
        if (compactLower.contains("javascript:") || compactLower.contains("vbscript:")) {
            throw error(path, "Disallowed script URI scheme detected");
        }
    }

    private static void validateSafeLinkHref(String href, String path) {
        validateSafeString(href, path);
        String trimmed = href.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        String compactLower = stripControlAndWhitespace(trimmed).toLowerCase(Locale.ROOT);
        if (compactLower.startsWith("javascript:")
                || compactLower.startsWith("vbscript:")
                || compactLower.startsWith("data:")) {
            throw error(path, "Unsafe link href scheme");
        }
        boolean allowedPrefix = compactLower.startsWith("https://")
                || compactLower.startsWith("http://")
                || compactLower.startsWith("mailto:")
                || compactLower.startsWith("tel:")
                || compactLower.startsWith("/")
                || compactLower.startsWith("#");
        if (!allowedPrefix) {
            throw error(path, "Link href must use http(s), mailto, tel, or relative path");
        }
    }

    private static String stripControlAndWhitespace(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (!Character.isISOControl(ch) && !Character.isWhitespace(ch)) {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static Map<?, ?> requireMap(Object value, String path) {
        if (!(value instanceof Map<?, ?> map)) {
            throw error(path, "Expected object at " + path);
        }
        return map;
    }

    private static List<?> requireNonEmptyList(Object value, String path) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw error(path, "Expected non-empty array at " + path);
        }
        return list;
    }

    private static List<?> asOptionalList(Object value, String path) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw error(path, "Expected array at " + path);
        }
        return list;
    }

    private static String asString(Object value) {
        return value instanceof String s ? s : null;
    }

    private static String requireString(Object value, String path) {
        if (!(value instanceof String s)) {
            throw error(path, "Expected string at " + path);
        }
        return s;
    }

    private static String requireNonBlankString(Object value, String path) {
        if (!(value instanceof String s) || s.isBlank()) {
            throw error(path, "Expected non-blank string at " + path);
        }
        return s;
    }

    private static int requireWholeInt(Object value, String path) {
        if (value instanceof Integer i) {
            return i;
        }
        if (value instanceof Long l && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
            return l.intValue();
        }
        if (value instanceof Number n) {
            double d = n.doubleValue();
            if (Double.isFinite(d) && d == Math.rint(d)
                    && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                return (int) d;
            }
        }
        throw error(path, "Expected integer value at " + path);
    }

    private static double requireFiniteNumber(Object value, String path) {
        if (!(value instanceof Number n)) {
            throw error(path, "Expected numeric value at " + path);
        }
        double d = n.doubleValue();
        if (!Double.isFinite(d)) {
            throw error(path, "Expected finite numeric value at " + path);
        }
        return d;
    }

    private static CvValidationException error(String field, String message) {
        return new CvValidationException(message, List.of(new FieldError(field, "VALIDATION_FAILED", message)));
    }

    private static final class ValidationContext {
        int nodeCount;
        int totalTextChars;
        int sectionCount;
        int totalItemCount;
        int basicsSectionCount;
        int avatarCount;
        final Set<String> seenCvIds = new HashSet<>();
        final Set<String> seenSectionKinds = new HashSet<>();
        final Set<String> avatarAssetIds = new LinkedHashSet<>();

        void enterNode(int depth, String path) {
            if (depth > MAX_DEPTH) {
                throw error(path, "Document depth must not exceed " + MAX_DEPTH);
            }
            nodeCount++;
            if (nodeCount > MAX_NODE_COUNT) {
                throw error(path, "Document node count must not exceed " + MAX_NODE_COUNT);
            }
        }
    }
}
