package com.searchjob.subscription.adapter.in.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.application.port.in.CompanyHotPostUseCase;
import com.searchjob.subscription.domain.model.HotPostRequest;
import java.util.UUID;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class HotPostRequestConsumer {
  private final ObjectMapper mapper;
  private final CompanyHotPostUseCase hotPosts;

  public HotPostRequestConsumer(ObjectMapper mapper, CompanyHotPostUseCase hotPosts) {
    this.mapper = mapper;
    this.hotPosts = hotPosts;
  }

  @KafkaListener(
      topics = "${subscription.kafka.hot-request-topic:searchjob.hot-post.requests}",
      groupId = "subscription-hot-posts",
      containerFactory = "hotPostListenerFactory",
      autoStartup = "${spring.kafka.listener.auto-startup:true}")
  public void onRequest(String message) throws com.fasterxml.jackson.core.JsonProcessingException {
    var root = mapper.readTree(message);
    var payload = root.path("payload");
    switch (root.path("eventType").asText()) {
      case "hot_post.requested" ->
          hotPosts.requestHotPost(mapper.treeToValue(payload, HotPostRequest.class));
      case "hot_post.release_requested" ->
          hotPosts.releaseUnappliedGrant(UUID.fromString(payload.path("grantId").asText()));
      default -> {}
    }
  }
}
