package com.searchjob.company.adapter.out.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ProjectionClientFirstPageTest {

  @Test
  void should_skipPitOnFirstPageAndKeepPitOnDeeperPages() throws Exception {
    List<String> paths = new CopyOnWriteArrayList<>();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          String fullPath =
              exchange.getRequestURI().getPath()
                  + (exchange.getRequestURI().getQuery() != null
                      ? "?" + exchange.getRequestURI().getQuery()
                      : "");
          paths.add(exchange.getRequestMethod() + " " + fullPath);
          String body;
          if (fullPath.contains("/_pit")) {
            body = "{\"id\":\"pit-1\"}";
          } else {
            body =
                "{\"pit_id\":\"pit-1\",\"hits\":{\"total\":{\"value\":2},"
                    + "\"hits\":[{\"_source\":{\"id\":\"c-1\"},\"sort\":[\"c-1\"]}]}}";
          }
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
          }
        });
    server.start();
    try {
      String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
      ProjectionClient client =
          new ProjectionClient(new ObjectMapper(), baseUrl, "", Duration.ofSeconds(3), "searchjob_companies_v1");

      ProjectionClient.Page firstPage =
          client.page(Map.of("match_all", Map.of()), List.of(Map.of("id", "asc")), 0, 10);

      assertThat(firstPage.total()).isEqualTo(2);
      assertThat(firstPage.sources()).hasSize(1);
      assertThat(paths)
          .containsExactly("POST /searchjob_companies_v1/_search?allow_partial_search_results=false");

      paths.clear();
      client.page(Map.of("match_all", Map.of()), List.of(Map.of("id", "asc")), 1, 1);
      assertThat(paths).anyMatch(p -> p.startsWith("POST /searchjob_companies_v1/_pit"));
      assertThat(paths).anyMatch(p -> p.startsWith("DELETE /_pit"));
    } finally {
      server.stop(0);
    }
  }
}
