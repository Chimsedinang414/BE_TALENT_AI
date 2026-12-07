package com.searchjob.profile.adapter.out.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CvTemplateMongoAdapterTest {
    @Test
    @SuppressWarnings("unchecked")
    void seedsOnlyMissingTemplatesAndReadsContentFromDatabase() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ObjectProvider<MongoTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mongo);
        ObjectMapper mapper = new ObjectMapper();
        CvTemplateSeedResourceAdapter defaults = new CvTemplateSeedResourceAdapter(mapper);
        CvTemplateMongoAdapter adapter = new CvTemplateMongoAdapter(provider, mapper, defaults);

        adapter.seedMissingTemplates();
        ArgumentCaptor<Update> updates = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(6)).upsert(any(Query.class), updates.capture(), eq("cv_templates"));
        assertThat(updates.getAllValues()).allSatisfy(update -> {
            assertThat(update.getUpdateObject()).containsOnlyKeys("$setOnInsert");
            assertThat((Document) update.getUpdateObject().get("$setOnInsert"))
                    .containsKeys("template", "content", "sectionLabels");
        });
        Document stored = new Document("template", mapper.convertValue(defaults.findTemplateById("modern-5").orElseThrow(), Document.class))
                .append("content", new Document("stored", true));
        when(mongo.findById("modern-5", Document.class, "cv_templates")).thenReturn(stored);
        assertThat(adapter.findSeedContent("modern-5").orElseThrow()).containsEntry("stored", true);
        assertThat(adapter.findTemplateById("modern-5").orElseThrow().id()).isEqualTo("modern-5");
        assertThat(adapter.findSeedContent("unknown")).isEmpty();
    }
}
