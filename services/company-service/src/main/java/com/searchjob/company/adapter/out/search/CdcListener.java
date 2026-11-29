package com.searchjob.company.adapter.out.search;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public final class CdcListener {
  private final CdcProjector projector;

  public CdcListener(CdcProjector projector) {
    this.projector = projector;
  }

  @KafkaListener(
      id = "companyProjection",
      groupId = "${company.cqrs.consumer-group:company-projection-v1}",
      topicPattern =
          "${company.cqrs.topic-pattern:company-cdc\\.company\\.(companies|industries|locations)}",
      autoStartup = "${company.cqrs.consumer-enabled:true}",
      containerFactory = "companyCdcListenerFactory")
  public void consume(org.apache.kafka.clients.consumer.ConsumerRecord<String, String> record) {
    projector.project(record.value());
  }
}
