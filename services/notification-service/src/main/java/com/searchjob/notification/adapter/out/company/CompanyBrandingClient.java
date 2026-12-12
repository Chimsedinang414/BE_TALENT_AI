package com.searchjob.notification.adapter.out.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Optional public branding lookup. Unavailable images must never prevent an invitation. */
@Component
public class CompanyBrandingClient {
    private final String baseUrl;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();

    public CompanyBrandingClient(@Value("${notification.company-service-url:http://company-service:3003}") String baseUrl,
            ObjectMapper mapper) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.mapper = mapper;
    }

    public String logoUrl(String companyId) {
        try {
            var id = UUID.fromString(companyId);
            var request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/companies/" + id))
                    .timeout(Duration.ofSeconds(2)).header("Accept", "application/json").GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return "";
            var data = mapper.readTree(response.body()).path("data");
            String logo = data.path("logoUrl").asText("");
            if (logo.isBlank()) return "";
            var uri = URI.create(logo);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null ? logo : "";
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception ex) {
            return "";
        }
    }
}
