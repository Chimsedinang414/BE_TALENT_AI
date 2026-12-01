package com.searchjob.company.configuration;

import com.searchjob.company.adapter.out.search.*;
import java.time.Duration;
import java.util.*;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.*;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class CqrsConfiguration {
  @Bean
  ProjectionClient projectionClient(
      ObjectMapper mapper,
      @Value("${company.cqrs.elasticsearch-url:http://localhost:9200}") String url,
      @Value("${company.cqrs.elasticsearch-api-key:}") String apiKey,
      @Value("${company.cqrs.http-timeout:PT5S}") Duration timeout,
      @Value("${company.cqrs.index:searchjob_companies_v1}") String index) {
    return new ProjectionClient(mapper, url, apiKey, timeout, index);
  }

  @Bean(name = "companyCdcListenerFactory")
  ConcurrentKafkaListenerContainerFactory<String, String> cdcListenerFactory(
      ConsumerFactory<?, ?> defaults) {
    var props = new HashMap<>(defaults.getConfigurationProperties());
    props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    props.put(ConsumerConfig.METADATA_MAX_AGE_CONFIG, 5000);
    props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 20);
    var f = new ConcurrentKafkaListenerContainerFactory<String, String>();
    f.setConsumerFactory(new DefaultKafkaConsumerFactory<>(props));
    f.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
    var errors = new DefaultErrorHandler(new FixedBackOff(2000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    errors.setClassifications(Map.of(Exception.class, true), true);
    f.setCommonErrorHandler(errors);
    return f;
  }

  @Bean
  com.searchjob.company.application.port.in.CompanyQueryUseCase companyQueries(
      com.searchjob.company.application.port.out.CompanyQueries queries) {
    return new com.searchjob.company.application.service.CompanyQueryService(queries);
  }

  @Bean
  com.searchjob.company.application.port.in.CompanyCatalogQueryUseCase companyCatalogQueries(
      com.searchjob.company.application.port.out.CompanyCatalogQueries queries) {
    return new com.searchjob.company.application.service.CompanyCatalogQueryService(queries);
  }
}
