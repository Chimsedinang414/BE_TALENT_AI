package com.searchjob.jobpostingservice.application.result;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

class JobReadModelDeserializationTests {
  @Test
  void missingIsHotInOlderElasticsearchDocumentsDefaultsToFalse() throws Exception {
    ObjectMapper mapper = new ObjectMapper().rebuild()
        .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .build();
    String json = """
        {
          "data": {},
          "publicData": {},
          "summary": {},
          "deleted": false,
          "eligible": true,
          "skills": []
        }
        """;

    JobReadModel model = mapper.readValue(json, JobReadModel.class);

    assertThat(model.data().isHot()).isFalse();
    assertThat(model.publicData().isHot()).isFalse();
    assertThat(model.summary().isHot()).isFalse();
    var output = mapper.valueToTree(model);
    assertThat(output.path("data").path("isHot").isBoolean()).isTrue();
    assertThat(output.path("data").path("isHot").asBoolean()).isFalse();
    assertThat(output.path("publicData").path("isHot").isBoolean()).isTrue();
    assertThat(output.path("summary").path("isHot").isBoolean()).isTrue();
    assertThat(model.data().at(Instant.EPOCH).isHot()).isFalse();
    assertThat(model.publicData().at(Instant.EPOCH).isHot()).isFalse();
    assertThat(model.summary().at(Instant.EPOCH).isHot()).isFalse();
  }
}
