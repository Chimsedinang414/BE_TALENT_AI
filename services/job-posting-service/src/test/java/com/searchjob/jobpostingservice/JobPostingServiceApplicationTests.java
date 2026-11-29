package com.searchjob.jobpostingservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@org.springframework.test.context.TestPropertySource(properties = {"jobs.cqrs.read-store=postgres", "jobs.cqrs.consumer-enabled=false"})
@SpringBootTest(properties = "jobs.grpc.enabled=false")
class JobPostingServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
