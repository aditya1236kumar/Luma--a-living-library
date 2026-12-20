package com.luma.books.discovery;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@EnableConfigurationProperties(CatalogOptions.class)
final class OpenLibraryClient {
    private final CatalogOptions options;
    private final JsonMapper mapper;
    private final HttpClient http;
    private final ReentrantLock gate = new ReentrantLock(true);
    private long nextStart = System.nanoTime();
    private volatile Instant unavailableUntil = Instant.EPOCH;

    OpenLibraryClient(CatalogOptions options, JsonMapper mapper) {
        this.options = options;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(options.connectTimeout()).build();
    }

    JsonNode get(String path) {
        String agent = "LumaLibrary/2.0" + (options.contact().isEmpty() ? "" : " (" + options.contact() + ")");
        var request = HttpRequest.newBuilder(options.baseUrl().resolve(path))
                .header("User-Agent", agent).header("Accept", "application/json")
                .timeout(options.requestTimeout()).GET().build();
        for (int attempt = 0; ; attempt++) {
            try {
                awaitPermit();
                var response = fetch(request);
                int status = response.statusCode();
                if (status == 200) {
                    if (response.body().length > 4_000_000) throw CatalogFailure.malformed();
                    JsonNode data = mapper.readTree(response.body());
                    if (data == null || !data.isObject() || data.has("error")) throw CatalogFailure.malformed();
                    return data;
                }
                if (status == 404 && !path.startsWith("/search.json")) throw CatalogFailure.missing();
                if (status == 429 || (status == 503 && response.headers().firstValue("Retry-After").isPresent())) {
                    pause(response.headers().firstValue("Retry-After").orElse("60"));
                    throw CatalogFailure.busy();
                }
                if (status != 502 && status != 503 && status != 504 && status != 500 && status != 408) {
                    throw CatalogFailure.malformed();
                }
                if (attempt == options.retries()) {
                    if (status == 504 || status == 408) throw timeout();
                    throw CatalogFailure.busy();
                }
                Thread.sleep(350L << attempt);
            } catch (JacksonException invalid) {
                throw CatalogFailure.malformed();
            } catch (TimeoutException | ExecutionException failure) {
                if (attempt == options.retries()) {
                    if (failure instanceof TimeoutException || failure.getCause() instanceof HttpTimeoutException) {
                        throw timeout();
                    }
                    throw new CatalogFailure(HttpStatus.BAD_GATEWAY, "Could not reach Open Library.");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw CatalogFailure.busy();
            }
        }
    }

    private HttpResponse<byte[]> fetch(HttpRequest request)
            throws InterruptedException, ExecutionException, TimeoutException {
        var response = http.sendAsync(request, HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), 4_000_000L));
        try {
            return response.get(options.requestTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } finally {
            if (!response.isDone()) response.cancel(true);
        }
    }

    // A fair, bounded wait spaces all attempts, including retries and metadata requests.
    private void awaitPermit() throws InterruptedException {
        if (!gate.tryLock(2, TimeUnit.SECONDS)) throw CatalogFailure.busy();
        try {
            if (Instant.now().isBefore(unavailableUntil)) throw CatalogFailure.busy();
            long delay = nextStart - System.nanoTime();
            if (delay > 0) TimeUnit.NANOSECONDS.sleep(delay);
            if (Instant.now().isBefore(unavailableUntil)) throw CatalogFailure.busy();
            nextStart = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(options.contact().isEmpty() ? 1000 : 334);
        } finally {
            gate.unlock();
        }
    }

    private synchronized void pause(String value) {
        Instant until;
        try {
            until = value.matches("[0-9]{1,9}") ? Instant.now().plusSeconds(Long.parseLong(value))
                    : ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException invalid) {
            until = Instant.now().plusSeconds(60);
        }
        if (until.isAfter(unavailableUntil)) unavailableUntil = until;
    }

    private CatalogFailure timeout() {
        return new CatalogFailure(HttpStatus.GATEWAY_TIMEOUT, "Open Library took too long to respond.");
    }
}
