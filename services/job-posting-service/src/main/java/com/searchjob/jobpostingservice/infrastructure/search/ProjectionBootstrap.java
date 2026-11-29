package com.searchjob.jobpostingservice.infrastructure.search;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "jobs.cqrs.read-store",
    havingValue = "elasticsearch",
    matchIfMissing = true)
public final class ProjectionBootstrap implements ApplicationRunner {
  private static final System.Logger LOG = System.getLogger(ProjectionBootstrap.class.getName());
  private final ProjectionClient elastic;

  public ProjectionBootstrap(ProjectionClient elastic) {
    this.elastic = elastic;
  }

  public void run(ApplicationArguments arguments) {
    initialize();
  }

  @Scheduled(fixedDelay = 10000)
  public void initialize() {
    try {
      elastic.initialize();
    } catch (RuntimeException e) {
      LOG.log(
          System.Logger.Level.WARNING,
          "Projection initialization pending; check Elasticsearch connectivity");
    }
  }
}
