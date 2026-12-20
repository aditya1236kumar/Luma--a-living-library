package com.luma.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/** Count cache hits as well as misses. Only trust the direct peer. */
final class CatalogLimit extends OncePerRequestFilter {
    private final Cache<String, AtomicInteger> windows = Caffeine.newBuilder().maximumSize(10000)
            .expireAfterWrite(Duration.ofMinutes(1)).build();
    private final MeterRegistry meters;
    private final int max;

    CatalogLimit(MeterRegistry meters, int max) {
        this.meters = meters;
        this.max = max;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if ((path.equals("/api/v1/suggestions") || path.startsWith("/api/v1/books"))
                && windows.get(request.getRemoteAddr(), ignored -> new AtomicInteger()).incrementAndGet() > max) {
            meters.counter("luma.catalog.rejected").increment();
            response.setHeader("Retry-After", "60");
            AccountProblem.write(response, HttpStatus.TOO_MANY_REQUESTS, "Too many catalog requests. Try again in a minute.");
            return;
        }
        chain.doFilter(request,response);
    }
}
