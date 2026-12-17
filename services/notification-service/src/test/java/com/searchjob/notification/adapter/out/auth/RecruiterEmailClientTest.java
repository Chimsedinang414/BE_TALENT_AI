package com.searchjob.notification.adapter.out.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class RecruiterEmailClientTest {
    @Test void acceptsOnlyMatchingRecipientsAndFailsClosed() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String id = UUID.randomUUID().toString();
        String secret = "t".repeat(32);
        server.createContext("/internal/notifications/recruiters/", exchange -> {
            boolean authorized = secret.equals(exchange.getRequestHeaders().getFirst("X-Service-Token"));
            byte[] body = ("{\"userId\":\"" + id + "\",\"email\":\"jobs@example.test\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(authorized ? 200 : 403, body.length);
            try (var stream = exchange.getResponseBody()) { stream.write(body); }
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        var mapper = new ObjectMapper();
        var client = new RecruiterEmailClient(base, secret, mapper);
        try {
            assertThat(client.lookup(id)).isEqualTo("jobs@example.test");
            assertThat(client.lookup(UUID.randomUUID().toString())).isEmpty();
            assertThat(new RecruiterEmailClient(base, "", mapper).lookup(id)).isEmpty();
            assertThat(new RecruiterEmailClient(base, "x".repeat(32), mapper).lookup(id)).isEmpty();
        } finally {
            server.stop(0);
        }
        assertThat(client.lookup(id)).isEmpty();
    }
}
