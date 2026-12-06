package com.searchjob.profile.adapter.out.seed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.domain.model.cv.CvContentCopySupport;
import com.searchjob.profile.domain.model.cv.CvDesign;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Classpath JSON resource adapter implementing {@link CvTemplateSeedPort}.
 */
@Component
public class CvTemplateSeedResourceAdapter implements CvTemplateSeedPort {

    private static final String DEFAULT_SEED_PATH = "cv-editor-template-seeds.json";

    private final CvTemplateCatalog catalog;
    private final Map<String, CvTemplateItem> templatesById;
    private final Map<String, Map<String, Object>> seedsByTemplateId;
    private final Map<String, Map<String, String>> sectionLabelsByLocale;

    @Autowired
    public CvTemplateSeedResourceAdapter(ObjectMapper objectMapper) {
        this(objectMapper, new ClassPathResource(DEFAULT_SEED_PATH));
    }

    public CvTemplateSeedResourceAdapter(ObjectMapper objectMapper, Resource seedResource) {
        SeedPayload payload = loadSeedPayload(objectMapper, seedResource);

        List<CvTemplateItem> items = payload.catalog() == null
                ? List.of()
                : payload.catalog().stream().map(SeedCatalogItem::toDomain).toList();
        this.catalog = new CvTemplateCatalog(payload.schemaVersion(), items);

        Map<String, CvTemplateItem> itemMap = new LinkedHashMap<>();
        for (CvTemplateItem item : items) {
            itemMap.put(item.id(), item);
        }
        this.templatesById = Collections.unmodifiableMap(itemMap);

        Map<String, Map<String, Object>> seedMap = new LinkedHashMap<>();
        if (payload.seeds() != null) {
            for (Map.Entry<String, Map<String, Object>> entry : payload.seeds().entrySet()) {
                seedMap.put(entry.getKey(), CvContentCopySupport.deepImmutableMap(entry.getValue()));
            }
        }
        this.seedsByTemplateId = Collections.unmodifiableMap(seedMap);

        Map<String, Map<String, String>> labelMap = new LinkedHashMap<>();
        if (payload.sectionLabels() != null) {
            for (Map.Entry<String, Map<String, String>> entry : payload.sectionLabels().entrySet()) {
                Map<String, String> labels = entry.getValue() == null
                        ? Map.of()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(entry.getValue()));
                labelMap.put(entry.getKey(), labels);
            }
        }
        this.sectionLabelsByLocale = Collections.unmodifiableMap(labelMap);
    }

    @Override
    public CvTemplateCatalog getCatalog() {
        return catalog;
    }

    @Override
    public Optional<CvTemplateItem> findTemplateById(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(templatesById.get(templateId));
    }

    @Override
    public Optional<Map<String, Object>> findSeedContent(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(seedsByTemplateId.get(templateId));
    }

    @Override
    public Map<String, String> getSectionLabels(String locale) {
        if (locale == null || locale.isBlank()) {
            return Map.of();
        }
        return sectionLabelsByLocale.getOrDefault(locale, Map.of());
    }

    private static SeedPayload loadSeedPayload(ObjectMapper objectMapper, Resource resource) {
        if (objectMapper == null) {
            throw new IllegalArgumentException("ObjectMapper is required");
        }
        if (resource == null || !resource.exists()) {
            throw new IllegalStateException("CV template seed resource not found: " + resource);
        }
        try (InputStream is = resource.getInputStream()) {
            SeedPayload payload = objectMapper.readValue(is, SeedPayload.class);
            if (payload == null) {
                throw new IllegalStateException("CV template seed resource is empty: " + resource);
            }
            return payload;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load CV template seed resource: " + resource, ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedPayload(
            int schemaVersion,
            List<SeedCatalogItem> catalog,
            Map<String, Map<String, String>> sectionLabels,
            Map<String, Map<String, Object>> seeds
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedCatalogItem(
            String id,
            String name,
            String previewAssetKey,
            List<String> supportedLocales,
            SeedDesign defaultDesign
    ) {
        CvTemplateItem toDomain() {
            CvDesign design = defaultDesign == null
                    ? null
                    : new CvDesign(
                            defaultDesign.fontFamily(),
                            defaultDesign.fontSizePx(),
                            defaultDesign.lineHeight(),
                            defaultDesign.accentColor(),
                            defaultDesign.sectionSpacingPx()
                    );
            return new CvTemplateItem(id, name, previewAssetKey, supportedLocales, design);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedDesign(
            String fontFamily,
            int fontSizePx,
            double lineHeight,
            String accentColor,
            int sectionSpacingPx
    ) {
    }
}
