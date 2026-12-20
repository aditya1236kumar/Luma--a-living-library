package com.luma.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;

@Configuration
class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        String id = "pbkdf2-sha256-v1";
        var encoder = new Pbkdf2PasswordEncoder("", 16, 600_000,
                Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
        return new DelegatingPasswordEncoder(id, java.util.Map.of(id, encoder));
    }

    @Bean
    SecurityFilterChain web(HttpSecurity http, AccountService accounts, AuthOptions options, AuthLimits limits,
                            io.micrometer.core.instrument.MeterRegistry meters,
                            @org.springframework.beans.factory.annotation.Value("${luma.catalog.requests-per-minute:120}") int max)
            throws Exception {
        http.cors(Customizer.withDefaults())
                .csrf(Customizer.withDefaults())
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .securityContext(context -> context.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .addFilterBefore(new CatalogLimit(meters,max), SecurityContextHolderFilter.class)
                .addFilterAfter(new ReaderSession(accounts, limits), SecurityContextHolderFilter.class)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) ->
                                AccountProblem.write(res, HttpStatus.UNAUTHORIZED, "Sign in to continue."))
                        .accessDeniedHandler((req, res, ex) ->
                                AccountProblem.write(res, HttpStatus.FORBIDDEN, "Request denied. Refresh and try again.")))
                .authorizeHttpRequests(routes -> routes
                        .requestMatchers("/api/v1/health", "/actuator/health/**", "/error",
                                "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/books", "/api/v1/books/**",
                                "/api/v1/suggestions").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf", "/api/v1/auth/session",
                                "/api/oauth2/authorization/google", "/api/login/oauth2/code/google").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/verify",
                                "/api/v1/auth/login", "/api/v1/auth/logout", "/api/v1/auth/forgot",
                                "/api/v1/auth/reset").permitAll()
                        .requestMatchers("/actuator/metrics", "/actuator/metrics/**", "/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/me", "/api/v1/me/**").hasAnyRole("USER", "ADMIN")
                        .anyRequest().denyAll());

        if (options.googleEnabled()) {
            var google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId(options.clientId).clientSecret(options.clientSecret)
                    .redirectUri(options.origin + "/api/login/oauth2/code/google")
                    .scope("openid", "profile", "email").build();
            var clients = new InMemoryClientRegistrationRepository(google);
            http.oauth2Login(oauth -> oauth.clientRegistrationRepository(clients)
                    // Drop provider tokens with the pre-login session once local sign-in succeeds.
                    .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                    .authorizationEndpoint(endpoint -> endpoint.baseUri("/api/oauth2/authorization"))
                    .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/login/oauth2/code/*"))
                    .failureHandler((req, res, error) -> res.sendRedirect(options.origin + "/login?google=failed"))
                    .successHandler((req, res, authentication) -> {
                        var principal = (OidcUser) authentication.getPrincipal();
                        try {
                            var identity = accounts.google(principal.getSubject(), principal.getEmail(),
                                    principal.getEmailVerified(), principal.getFullName());
                            ReaderSession.start(req, identity);
                        } catch (RuntimeException failure) {
                            ReaderSession.end(req);
                            res.sendRedirect(options.origin + "/login?google=failed");
                            return;
                        }
                        res.sendRedirect(options.origin + "/profile");
                    }));
        }
        return http.build();
    }
}
