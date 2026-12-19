package com.luma.auth;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
final class AuthOptions {
    final String origin;
    final String clientId;
    final String clientSecret;
    final String sender;

    AuthOptions(@Value("${luma.auth.origin}") String origin,
                @Value("${GOOGLE_CLIENT_ID:}") String clientId,
                @Value("${GOOGLE_CLIENT_SECRET:}") String clientSecret,
                @Value("${luma.auth.sender}") String sender, Environment environment) {
        var uri = URI.create(origin);
        boolean local = environment.matchesProfiles("dev") && "http".equals(uri.getScheme())
                && ("localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost()));
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null || !uri.getPath().isEmpty()
                || (!local && !"https".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("APP_ORIGIN must be an HTTPS origin or local dev origin");
        }
        if (clientId.isBlank() != clientSecret.isBlank()) {
            throw new IllegalArgumentException("Set both Google OAuth client settings or neither");
        }
        this.origin = origin;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.sender = sender;
    }

    boolean googleEnabled() { return !clientId.isBlank(); }
}
