package com.searchjob.jobpostingservice.infrastructure.messaging;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class HotPostDecisionConsumer {
  private final ObjectMapper mapper;
  private final HotPostWorkflowJdbcAdapter workflow;

  public HotPostDecisionConsumer(ObjectMapper mapper, HotPostWorkflowJdbcAdapter workflow) {
    this.mapper = mapper;
    this.workflow = workflow;
  }

  @KafkaListener(
      topics = "${jobs.hot-posts.subscription-topic:searchjob.subscription.events}",
      groupId = "jobs-hot-post-decisions",
      containerFactory = "jobsCdcListenerFactory",
      autoStartup = "${spring.kafka.listener.auto-startup:true}")
  public void onDecision(String message) {
    var root = mapper.readTree(message);
    String type = root.path("eventType").asText("");
    if (!type.startsWith("hot_post.")) return;
    workflow.apply(
        type, mapper.treeToValue(root.path("payload"), HotPostWorkflowJdbcAdapter.Decision.class));
  }
}
