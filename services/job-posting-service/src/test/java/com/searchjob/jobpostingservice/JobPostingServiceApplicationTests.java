package com.searchjob.jobpostingservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "jobs.grpc.enabled=false")
class JobPostingServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
