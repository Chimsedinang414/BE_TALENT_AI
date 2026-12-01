package com.searchjob.application.cqrs;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.infrastructure.search.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import tools.jackson.databind.ObjectMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class ElasticsearchDriverTests {
    HttpServer server;
    final ObjectMapper mapper = new ObjectMapper();
    final AtomicReference<String> body = new AtomicReference<>(), path = new AtomicReference<>(), method = new AtomicReference<>();
    String response = "{}"; int status = 200;
    ElasticsearchProjectionClient client;
    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            path.set(exchange.getRequestURI().toString()); method.set(exchange.getRequestMethod());
            byte[] payload = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status,payload.length);
            try(var out=exchange.getResponseBody()){ out.write(payload); }
        }); server.start();
        client = new ElasticsearchProjectionClient(mapper,"http://127.0.0.1:"+server.getAddress().getPort(),"",Duration.ofSeconds(2),"applications","history");
    }
    @AfterEach void stop(){ server.stop(0); }
    @Test void indexingUsesDeterministicIdAndExternalWalPosition() {
        UUID id=UUID.randomUUID(); client.index("applications",id,987,Map.of("deleted",false));
        assertEquals("PUT",method.get()); assertEquals("/applications/_doc/"+id+"?version_type=external&version=987",path.get());
    }
    @Test void oldOrDuplicateEventIsSafeButOtherIndexingFailuresRemainRetryable() {
        status=409; response="{\"error\":{\"type\":\"version_conflict_engine_exception\"}}";
        assertDoesNotThrow(()->client.index("applications",UUID.randomUUID(),10,Map.of()));
        status=503;
        assertThrows(ApplicationException.class,()->client.index("applications",UUID.randomUUID(),11,Map.of()));
    }
    @Test void listingScopesByAuthenticatedApplicantAndCompanyAndRequestsExactTotals() {
        response="{\"hits\":{\"total\":{\"value\":0},\"hits\":[]}}";
        UUID applicant=UUID.randomUUID(),company=UUID.randomUUID();
        var queries=new ElasticsearchApplicationQueries(client,mapper);
        var page=queries.list(applicant,null,company,null,0,20);
        assertEquals(0,page.totalElements());
        var query=mapper.readTree(body.get());
        assertTrue(query.path("track_total_hits").asBoolean());
        assertTrue(body.get().contains(applicant.toString())); assertTrue(body.get().contains(company.toString()));
        assertTrue(body.get().contains("\"deleted\":false"));
        assertTrue(path.get().contains("allow_partial_search_results=false"));
    }
    @Test void partialSearchesAndTimeoutsNeverLookLikeSuccessfulEmptyPages() {
        response="{\"timed_out\":true,\"hits\":{\"total\":{\"value\":0},\"hits\":[]}}";
        var queries=new ElasticsearchApplicationQueries(client,mapper);
        assertThrows(ApplicationException.class,()->queries.list(null,null,null,null,0,20));
        response="{\"_shards\":{\"failed\":1}}";
        assertThrows(ApplicationException.class,()->queries.list(null,null,null,null,0,20));
    }
    @Test void missingDocumentDiffersFromUnavailableIndexAndQueriesNeverInitializeIndices() {
        var queries=new ElasticsearchApplicationQueries(client,mapper);
        status=404; response="{\"found\":false}";
        assertTrue(queries.findById(UUID.randomUUID()).isEmpty()); assertEquals("GET",method.get());
        response="{\"error\":{\"type\":\"index_not_found_exception\"}}";
        assertThrows(ApplicationException.class,()->queries.findById(UUID.randomUUID()));
    }
    @Test void deleteMarkersAreNeverExposedAsApplications() {
        response="{\"_source\":{\"deleted\":true}}";
        assertTrue(new ElasticsearchApplicationQueries(client,mapper).findById(UUID.randomUUID()).isEmpty());
    }
}
