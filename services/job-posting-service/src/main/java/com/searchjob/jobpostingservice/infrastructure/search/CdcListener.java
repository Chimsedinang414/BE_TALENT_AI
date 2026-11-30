package com.searchjob.jobpostingservice.infrastructure.search;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public final class CdcListener {
  private final CdcProjector projector;

  public CdcListener(CdcProjector projector) {
    this.projector = projector;
  }

  @KafkaListener(
      id = "jobsProjection",
      groupId = "${jobs.cqrs.consumer-group:jobs-projection-v1}",
      topicPattern =
          "${jobs.cqrs.topic-pattern:jobs-cdc\\.jobs\\.(job_posts|job_requirement_skills|job_post_locations|skills|job_categories|company_visibility|user_visibility)}",
      autoStartup = "${jobs.cqrs.consumer-enabled:true}",
      containerFactory = "jobsCdcListenerFactory")
  public void consume(org.apache.kafka.clients.consumer.ConsumerRecord<String, String> record) {
    projector.project(record.value());
  }
}
