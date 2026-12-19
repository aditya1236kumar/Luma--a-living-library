package com.luma.books.discovery;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("luma.catalog")
record CatalogOptions(URI baseUrl, String contact, Duration connectTimeout,
                      Duration requestTimeout, int retries, Duration cacheTtl) {
    CatalogOptions {
        if (!baseUrl.isAbsolute() || baseUrl.getHost() == null || baseUrl.getUserInfo() != null
                || baseUrl.getQuery() != null || baseUrl.getFragment() != null
                || !("https".equals(baseUrl.getScheme()) || ("http".equals(baseUrl.getScheme())
                && ("127.0.0.1".equals(baseUrl.getHost()) || "localhost".equals(baseUrl.getHost()))))) {
            throw new IllegalArgumentException("Catalog requires HTTPS or a local test server");
        }
        contact = contact == null ? "" : contact.strip();
        if (!contact.isBlank() && !contact.matches("[a-zA-Z0-9._+-]+@[a-zA-Z0-9.-]+")) {
            throw new IllegalArgumentException("Provide an Open Library contact email or leave it blank");
        }
        if (retries < 0 || retries > 2 || connectTimeout.toMillis() < 1 || requestTimeout.toMillis() < 1
                || requestTimeout.toSeconds() > 30 || cacheTtl.toSeconds() < 1) {
            throw new IllegalArgumentException("Invalid catalog timeout, retry count or cache duration");
        }
    }
}
