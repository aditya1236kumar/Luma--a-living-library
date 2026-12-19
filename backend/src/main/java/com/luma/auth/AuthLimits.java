package com.luma.auth;

import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Per-process fixed windows. Never trust caller-supplied forwarding headers. */
@Component
final class AuthLimits {
    private final Map<String, Integer> attempts = new HashMap<>();
    private long window;

    synchronized void check(String address, String action, String email) {
        long now = System.currentTimeMillis() / 600_000;
        if (now != window) {
            attempts.clear();
            window = now;
        }
        count("ip:" + address, 60);
        if (email != null) count(action + ":" + email, "login".equals(action) ? 10 : 5);
    }

    private void count(String key, int max) {
        int previous = attempts.getOrDefault(key, 0);
        if (previous >= max || attempts.size() >= 50_000) {
            throw new AccountProblem(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again in ten minutes.");
        }
        attempts.put(key, previous + 1);
    }
}
