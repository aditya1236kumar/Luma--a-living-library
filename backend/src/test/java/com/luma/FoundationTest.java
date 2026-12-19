package com.luma;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class FoundationTest extends DatabaseTestSupport {
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void readinessRequiresMigratedPostgres() throws Exception {
        assertThat(jdbc.queryForObject("SELECT '[1,2]'::vector <-> '[4,6]'::vector", Double.class))
                .isEqualTo(5.0);
        var response = send("/api/v1/health", "GET", null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
        assertThat(response.headers().firstValue("cache-control")).contains("no-store");
    }

    @Test
    void publishesReadinessContract() throws Exception {
        var response = send("/v3/api-docs", "GET", null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"/api/v1/health\"", "\"503\"");
    }

    @Test
    void restrictsCorsToTheConfiguredFrontend() throws Exception {
        var allowed = send("/api/v1/health", "GET", "https://reader.example");
        assertThat(allowed.headers().firstValue("access-control-allow-origin")).contains("https://reader.example");
        var denied = send("/api/v1/health", "GET", "https://other.example");
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(denied.headers().firstValue("access-control-allow-origin")).isEmpty();
    }

    @Test
    void blocksUnlistedRoutesAndMissingCsrfTokens() throws Exception {
        var missing = send("/api/v1/missing", "GET", null);
        assertThat(missing.statusCode()).isEqualTo(401);
        assertThat(missing.headers().firstValue("content-type").orElseThrow()).startsWith("application/problem+json");
        assertThat(missing.body()).contains("UNAUTHORIZED", "traceId").doesNotContain("Exception");
        var method = send("/api/v1/health", "POST", null);
        assertThat(method.statusCode()).isEqualTo(403);
        assertThat(method.body()).contains("FORBIDDEN", "traceId");
    }

    private HttpResponse<String> send(String path, String method, String origin) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (origin != null) {
            request.header("Origin", origin);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
