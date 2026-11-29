package com.searchjob.application.config;

import com.cloudinary.Cloudinary;
import com.searchjob.application.infrastructure.configuration.StorageConfig;
import com.searchjob.application.infrastructure.storage.ResumeStorage;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class StorageConfigTests {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(StorageConfig.class, ResumeStorage.class)
            .withBean(Clock.class, Clock::systemUTC);

    @Test void requiresCredentialsByDefault() {
        runner.run(context -> assertThat(context).hasFailed());
    }

    @Test void explicitDisabledStorageAllowsLocalStartupWithoutCredentials() {
        runner.withPropertyValues("app.storage.enabled=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(Cloudinary.class);
                    assertThat(context).hasSingleBean(ResumeStorage.class);
                });
    }

    @Test void enabledStorageStartsWithCredentials() {
        runner.withPropertyValues("cloudinary.cloud-name=test-cloud", "cloudinary.api-key=fixture-key",
                "cloudinary.api-secret=fixture-secret")
                .run(context -> assertThat(context).hasSingleBean(ResumeStorage.class));
    }
}
