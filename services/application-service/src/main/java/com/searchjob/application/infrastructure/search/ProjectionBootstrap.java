package com.searchjob.application.infrastructure.search;

import org.slf4j.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public final class ProjectionBootstrap {
    private static final Logger log = LoggerFactory.getLogger(ProjectionBootstrap.class);
    private final ElasticsearchProjectionClient elastic;
    public ProjectionBootstrap(ElasticsearchProjectionClient elastic) { this.elastic = elastic; }

    @Scheduled(initialDelay = 0, fixedDelay = 10000)
    public void initialize() {
        try { elastic.initialize(); }
        catch (RuntimeException e) { log.warn("Application search indices unavailable; initialization will retry"); }
    }
}
