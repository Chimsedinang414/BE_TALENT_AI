package com.searchjob.application.cqrs;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.infrastructure.search.*;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "APP_TEST_ELASTICSEARCH_URL", matches = ".+")
class ElasticsearchPaginationIntegrationTests {
    @Test void deepPagesKeepExactCountsAndNanosecondOrderingWithoutIncreasingTheResultWindow() throws Exception {
        String url = System.getenv("APP_TEST_ELASTICSEARCH_URL");
        var mapper = new ObjectMapper();
        var elastic = new ElasticsearchProjectionClient(mapper,url,"",Duration.ofSeconds(15),
                "application_qa_deep_applications","application_qa_deep_history");
        var queries = new ElasticsearchApplicationQueries(elastic,mapper);
        UUID applicant=UUID.randomUUID(),company=UUID.randomUUID(),job=UUID.randomUUID();
        try {
            elastic.initialize();
            var bulk = new StringBuilder();
            for(int i=0;i<10005;i++) {
                UUID id = new UUID(0,i+1);
                var app = new ApplicationData(id,job,company,applicant,UUID.randomUUID(),"cv.pdf","application/pdf",42,1,
                        Map.of("title","Developer"),Map.of("custom",Map.of("details",List.of("kept"))),null,
                        ApplicationStatus.submitted,Instant.parse("2026-11-28T00:00:00Z").plusNanos(i),Instant.parse("2026-11-28T00:00:00Z"),0);
                var document = mapper.convertValue(app,Map.class);
                document.put("deleted",false); document.put("resumeObjectKey","private/key.pdf"); document.put("cdcLsn",100L);
                bulk.append(mapper.writeValueAsString(Map.of("index",Map.of("_index",elastic.applications(),"_id",id.toString())))).append('\n');
                bulk.append(mapper.writeValueAsString(document)).append('\n');
            }
            var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url+"/_bulk?refresh=wait_for"))
                    .timeout(Duration.ofSeconds(60)).header("Content-Type","application/x-ndjson")
                    .POST(HttpRequest.BodyPublishers.ofString(bulk.toString())).build(),HttpResponse.BodyHandlers.ofString());
            assertEquals(200,response.statusCode()); assertFalse(mapper.readTree(response.body()).path("errors").asBoolean(),response.body());
            var deep = queries.list(applicant,job,company,null,10000,1);
            assertEquals(10005,deep.totalElements()); assertEquals(10005,deep.totalPages());
            assertEquals(10005, queries.recruiterSummary(company).totalApplications());
            var counts = queries.recruiterApplicationCounts(company, Instant.parse("2026-11-01T00:00:00Z"),
                    Instant.parse("2026-11-29T00:00:00Z"), false);
            assertEquals(10005, counts.totalApplications());
            assertEquals(10005, counts.buckets().getFirst().count());
            assertEquals(new UUID(0,5),deep.items().getFirst().id());
            assertEquals(Map.of("custom",Map.of("details",List.of("kept"))),deep.items().getFirst().applicantSnapshot());
            assertEquals(0,queries.list(UUID.randomUUID(),null,null,null,10000,100).totalElements());
            assertTrue(queries.list(applicant,null,null,null,10000,100).items().isEmpty());
        } finally {
            // These fixed, QA-only indices belong exclusively to this test.
            elastic.request("DELETE","/application_qa_deep_applications",null);
            elastic.request("DELETE","/application_qa_deep_history",null);
        }
    }
}
