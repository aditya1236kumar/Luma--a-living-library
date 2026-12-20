package com.luma.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.luma.DatabaseTestSupport;
import com.luma.books.discovery.BookProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Runs the built SPA against the real filters, HTTP controllers, workers and PostgreSQL. */
@EnabledIfSystemProperty(named = "luma.browser", matches = "true")
class BrowserJourneyTest extends DatabaseTestSupport {
    @LocalServerPort int port;
    @MockitoBean JavaMailSender mail;
    @MockitoBean BookProvider books;
    @MockitoBean AiModels models;

    @DynamicPropertySource
    static void fixtures(DynamicPropertyRegistry properties) {
        properties.add("server.address", () -> "127.0.0.1");
        properties.add("management.health.mail.enabled", () -> false);
        properties.add("luma.auth.origin", () -> "http://127.0.0.1:4174");
        properties.add("luma.cors.allowed-origins", () -> "http://127.0.0.1:4174");
        properties.add("luma.documents.worker", () -> true);
        properties.add("luma.research.enabled", () -> true);
        properties.add("luma.research.worker", () -> true);
        properties.add("luma.research.chat-url", () -> "http://localhost:1111/v1");
        properties.add("luma.research.embedding-url", () -> "http://localhost:1112/v1");
        properties.add("luma.research.chat-model", () -> "fixture");
        properties.add("luma.research.embedding-model", () -> "fixture");
    }

    @Test
    void readerJourney(@TempDir Path inbox) throws Exception {
        doAnswer(
                        call -> {
                            SimpleMailMessage message = call.getArgument(0);
                            var text = message.getText();
                            var link =
                                    text.lines()
                                            .filter(
                                                    line ->
                                                            line.startsWith(
                                                                    "http://127.0.0.1:4174/"))
                                            .findFirst()
                                            .orElseThrow();
                            Files.writeString(
                                    inbox.resolve(
                                            link.contains("/verify#")
                                                    ? "verification"
                                                    : "deletion"),
                                    link);
                            return null;
                        })
                .when(mail)
                .send(any(SimpleMailMessage.class));

        var edition = new BookProvider.Edition(null, null, null, null, null, 200, List.of(), null);
        var work =
                new BookProvider.Work(
                        "OL93000012W",
                        "Orchard Survey",
                        List.of("Test Author"),
                        2024,
                        null,
                        1,
                        List.of("eng"),
                        edition,
                        List.of(),
                        List.of("Nature"));
        when(books.name()).thenReturn("openlibrary");
        when(books.validId(work.id())).thenReturn(true);
        when(books.search(any()))
                .thenAnswer(
                        call -> {
                            BookProvider.Query query = call.getArgument(0);
                            var hits =
                                    query.q().equals("Orchard")
                                            ? List.of(work)
                                            : List.<BookProvider.Work>of();
                            return new BookProvider.Results(hits, (long) hits.size(), true);
                        });
        when(models.embed(anyString())).thenReturn(new AiModels.Vector(new float[] {1, 0, 0}, 5));
        when(models.generate(anyString(), anyString(), any()))
                .thenAnswer(
                        call -> {
                            String context = call.getArgument(1);
                            assertThat(context).contains("47 heron nests", "How many");
                            Consumer<String> stream = call.getArgument(2);
                            stream.accept("Rowan counted 47 heron nests ");
                            stream.accept("[1].\n");
                            return new AiModels.Tokens(40, 10);
                        });

        Path frontend =
                Path.of(System.getProperty("luma.frontend", "../frontend")).toAbsolutePath();
        var runner =
                new ProcessBuilder("node", "node_modules/@playwright/test/cli.js", "test")
                        .directory(frontend.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(Path.of("target", "playwright.log").toFile());
        runner.environment().put("LUMA_TEST_INBOX", inbox.toString());
        runner.environment().put("API_PROXY_TARGET", "http://127.0.0.1:" + port);
        var child = runner.start();
        try {
            assertThat(child.waitFor(5, TimeUnit.MINUTES)).as("Playwright timed out").isTrue();
            assertThat(child.exitValue()).as("See backend/target/playwright.log").isZero();
            verify(books, atLeastOnce()).search(argThat(query -> query.q().equals("Orchard")));
            verify(models).generate(anyString(), anyString(), any());
        } finally {
            if (child.isAlive()) {
                child.descendants().forEach(ProcessHandle::destroy);
                child.destroy();
            }
        }
    }
}
