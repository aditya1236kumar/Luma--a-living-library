package com.luma.auth;

import java.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class ReaderSession extends OncePerRequestFilter {
    private static final String KEY = ReaderSession.class.getName();
    private final AccountService accounts;
    private final AuthLimits limits;

    ReaderSession(AccountService accounts, AuthLimits limits) {
        this.accounts = accounts;
        this.limits = limits;
    }

    static void start(HttpServletRequest request, AccountService.Identity identity) {
        end(request);
        request.getSession(true).setAttribute(KEY, identity);
    }

    static void end(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getServletPath();
        if (path.startsWith("/api/oauth2/") || path.equals("/api/v1/auth/csrf")) {
            try {
                limits.check(request.getRemoteAddr(), "bootstrap", null);
            } catch (AccountProblem problem) {
                AccountProblem.write(response, HttpStatus.TOO_MANY_REQUESTS, problem.getMessage());
                return;
            }
        }
        var session = request.getSession(false);
        if (session != null && session.getAttribute(KEY) instanceof AccountService.Identity id
                && (path.startsWith("/api/v1/") || path.startsWith("/actuator/metrics"))
                && !path.equals("/api/v1/health")) {
            var profile = accounts.current(id);
            if (profile == null) {
                end(request);
            } else {
                var authorities = profile.roles().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(profile, null, authorities));
                SecurityContextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }
}
