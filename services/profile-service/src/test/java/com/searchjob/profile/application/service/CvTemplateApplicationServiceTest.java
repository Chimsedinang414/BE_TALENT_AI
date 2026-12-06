package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.domain.model.cv.CvDesign;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class CvTemplateApplicationServiceTest {

    @Test
    @DisplayName("Should return template catalog from seed port")
    void should_return_template_catalog() {
        CvTemplateCatalog expected = new CvTemplateCatalog(1, List.of(
                new CvTemplateItem(
                        "modern-1",
                        "Chuyên nghiệp tối",
                        "cv/modern-1",
                        List.of("vi", "en", "ja", "zh"),
                        new CvDesign("Inter", 13, 1.5, "#FF9100", 24)
                )
        ));
        CvTemplateSeedPort seedPort = new CvTemplateSeedPort() {
            @Override
            public CvTemplateCatalog getCatalog() {
                return expected;
            }

            @Override
            public Optional<CvTemplateItem> findTemplateById(String templateId) {
                return expected.templates().stream().filter(t -> t.id().equals(templateId)).findFirst();
            }

            @Override
            public Optional<Map<String, Object>> findSeedContent(String templateId) {
                return Optional.empty();
            }

            @Override
            public Map<String, String> getSectionLabels(String locale) {
                return Map.of();
            }
        };

        CvTemplateApplicationService service = new CvTemplateApplicationService(seedPort);
        CvTemplateCatalog catalog = service.listTemplates();

        assertThat(catalog.schemaVersion()).isEqualTo(1);
        assertThat(catalog.templates()).hasSize(1);
        assertThat(catalog.templates().get(0).id()).isEqualTo("modern-1");
        assertThat(catalog.templates().get(0).defaultDesign().accentColor()).isEqualTo("#FF9100");
    }
}
