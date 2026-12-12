package com.searchjob.notification.adapter.out.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CompanyBrandingClientTest {
    @Test void optionalBrandingUsesPublicCompanyEndpointAndToleratesUnavailableOrUnsafeImages() throws Exception {
        String id = "53cdf5db-4b48-4013-b01e-5c3b6282faa0";
        var status = new AtomicInteger(200);
        var logo = new AtomicReference<>("https://images.example.test/logo.png");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies/" + id, exchange -> {
            byte[] bytes = ("{\"data\":{\"logoUrl\":\"" + logo.get() + "\"}}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var client = new CompanyBrandingClient("http://127.0.0.1:" + server.getAddress().getPort(), new ObjectMapper());
            assertThat(client.logoUrl(id)).isEqualTo(logo.get());
            logo.set("javascript:alert(1)");
            assertThat(client.logoUrl(id)).isEmpty();
            logo.set("");
            assertThat(client.logoUrl(id)).isEmpty();
            status.set(503);
            assertThat(client.logoUrl(id)).isEmpty();
            assertThat(client.logoUrl("../../private")).isEmpty();
            server.stop(0);
            assertThat(client.logoUrl(id)).isEmpty();
        } finally { server.stop(0); }
    }
}
