package com.searchjob.profile.adapter.out.seed;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import jakarta.annotation.PostConstruct;
import org.bson.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Templates live in MongoDB; the bundled JSON only supplies missing built-in templates. */
@Component
@Primary
public class CvTemplateMongoAdapter implements CvTemplateSeedPort {
    static final String COLLECTION = "cv_templates";
    private static final TypeReference<Map<String, Object>> CONTENT = new TypeReference<>() {};
    private final MongoTemplate mongo;
    private final ObjectMapper mapper;
    private final CvTemplateSeedResourceAdapter defaults;

    public CvTemplateMongoAdapter(ObjectProvider<MongoTemplate> provider, ObjectMapper mapper,
                                 CvTemplateSeedResourceAdapter defaults) {
        this.mongo = provider.getIfAvailable();
        this.mapper = mapper;
        this.defaults = defaults;
    }

    @PostConstruct
    public void seedMissingTemplates() {
        // Some isolated tests deliberately disable MongoDB auto-configuration.
        if (mongo == null) return;
        Map<String, Map<String, String>> labels = new LinkedHashMap<>();
        for (String locale : List.of("vi", "en", "ja", "zh")) labels.put(locale, defaults.getSectionLabels(locale));
        for (CvTemplateItem item : defaults.getCatalog().templates()) {
            Update update = new Update().setOnInsert("schemaVersion", 1)
                    .setOnInsert("template", mapper.convertValue(item, Document.class))
                    .setOnInsert("content", defaults.findSeedContent(item.id()).orElseThrow())
                    .setOnInsert("sectionLabels", labels);
            mongo.upsert(Query.query(Criteria.where("_id").is(item.id())), update, COLLECTION);
        }
    }

    @Override
    public CvTemplateCatalog getCatalog() {
        Query query = new Query().with(Sort.by("_id"));
        List<CvTemplateItem> items = database().find(query, Document.class, COLLECTION).stream()
                .map(row -> mapper.convertValue(row.get("template"), CvTemplateItem.class)).toList();
        return new CvTemplateCatalog(1, items);
    }

    @Override
    public Optional<CvTemplateItem> findTemplateById(String templateId) {
        return find(templateId).map(row -> mapper.convertValue(row.get("template"), CvTemplateItem.class));
    }

    @Override
    public Optional<Map<String, Object>> findSeedContent(String templateId) {
        return find(templateId).map(row -> mapper.convertValue(row.get("content"), CONTENT));
    }

    @Override
    public Map<String, String> getSectionLabels(String locale) {
        return find("modern-1").map(row -> {
            Map<String, Map<String, String>> labels = mapper.convertValue(row.get("sectionLabels"),
                    new TypeReference<Map<String, Map<String, String>>>() {});
            return labels.getOrDefault(locale, Map.of());
        }).orElse(Map.of());
    }

    private Optional<Document> find(String id) {
        if (id == null || !id.matches("modern-[1-6]")) return Optional.empty();
        return Optional.ofNullable(database().findById(id, Document.class, COLLECTION));
    }

    private MongoTemplate database() {
        if (mongo == null) throw new CvServiceUnavailableException("CV template database is unavailable");
        return mongo;
    }
}
