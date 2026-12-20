package com.luma.books.discovery;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenLibraryTest {
    record Reply(int status, String body, int delay) {}
    final ConcurrentLinkedQueue<Reply> replies = new ConcurrentLinkedQueue<>();
    final List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
    HttpServer server;
    CatalogService catalog;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            requests.add(URLDecoder.decode(exchange.getRequestURI().toString(), StandardCharsets.UTF_8));
            var reply = replies.poll();
            if (reply == null) reply = new Reply(500, "", 0);
            try (exchange) {
                try { Thread.sleep(reply.delay); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                byte[] content = reply.body.getBytes(StandardCharsets.UTF_8);
                if (reply.status == 429) exchange.getResponseHeaders().add("Retry-After", "30");
                exchange.sendResponseHeaders(reply.status, content.length);
                exchange.getResponseBody().write(content);
            } catch (IOException closedByTimeout) {
                if (reply.delay == 0) throw closedByTimeout;
            }
        });
        server.start();
        catalog = client(3000, 0);
    }

    private CatalogService client(int timeout, int retries) {
        var options = new CatalogOptions(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "test@example.invalid", Duration.ofSeconds(2), Duration.ofMillis(timeout), retries, Duration.ofMinutes(1));
        return new CatalogService(new OpenLibraryProvider(new OpenLibraryClient(options, JsonMapper.builder().build())), options);
    }

    @AfterEach
    void stop() { server.stop(0); }

    private BookProvider.Query query(String term) {
        return new BookProvider.Query(term,"all","",null,"","relevance",1,2);
    }

    @Test
    void truthfulCountsAndBoundedPageWithEscapesAndSparseAuthors() {
        replies.add(new Reply(200, """
                {"numFound":73, "numFoundExact":true, "docs": [
                  {"key":"/works/OL1W", "title":"Test \\"quote\\"","author_name":["A","B"],"subject":["Fantasy","Fantasy",null]},
                  {"key":"OL2W","title":"Second"},
                  {"key":"OL3W","title":"Excess"}]}
                """,0));
        var q = new BookProvider.Query("A & B","author","Fiction",1980,"eng","newest",2,2);
        var result = catalog.search(q);
        assertThat(result.cached()).isFalse();
        assertThat(result.data().total()).isEqualTo(73);
        assertThat(result.data().totalRelation()).isEqualTo("exact");
        assertThat(result.data().returned()).isEqualTo(2);
        assertThat(result.data().hasNext()).isTrue();
        assertThat(result.data().books().getFirst().authors()).containsExactly("A","B");
        assertThat(result.data().books().getFirst().subjects()).containsExactly("Fantasy");
        assertThat(result.data().books().getFirst().title()).contains("\"quote\"");
        assertThat(result.data().books().getLast().authors()).isEmpty();
        assertThat(catalog.search(q).cached()).isTrue();
        assertThat(requests).hasSize(1);
        assertThat(requests.getFirst()).contains("author:\"A & B\"", "subject:\"Fiction\"", "language:eng",
                "first_publish_year:1980", "page=2&limit=2&sort=new");
    }

    @Test
    void emptyUnknownEstimatedAndOutOfRangeRemainDistinct() {
        replies.add(new Reply(200, "{\"docs\":[],\"numFound\":0,\"numFoundExact\":true}",0));
        replies.add(new Reply(200, "{\"docs\":[]}",0));
        replies.add(new Reply(200, "{\"docs\":[{\"key\":\"OL3W\",\"title\":\"Third\"}],\"num_found\":71,\"numFoundExact\":false}",0));
        replies.add(new Reply(200, "{\"docs\":[],\"numFound\":2,\"numFoundExact\":true}",0));
        var empty = catalog.search(query("empty")).data();
        assertThat(empty.books()).isEmpty();
        assertThat(empty.total()).isZero();
        assertThat(catalog.search(query("unknown")).data().total()).isNull();
        assertThat(catalog.search(query("estimate")).data().totalRelation()).isEqualTo("estimated");
        var last = catalog.search(new BookProvider.Query("abc","title","",null,"","oldest",3,2)).data();
        assertThat(last.total()).isEqualTo(2);
        assertThat(last.hasNext()).isFalse();
        assertThat(requests.getLast()).contains("title:\"abc\"", "sort=old");
    }

    @Test
    void retryIsBoundedAndErrorsAreNeverCached() {
        catalog = client(3000,1);
        replies.add(new Reply(503,"",0));
        replies.add(new Reply(502,"",0));
        assertThatThrownBy(() -> catalog.search(query("a"))).isInstanceOf(CatalogFailure.class);
        assertThat(requests).hasSize(2);
        replies.add(new Reply(200,"{\"docs\":[]}",0));
        assertThat(catalog.search(query("a")).cached()).isFalse();
        assertThat(requests).hasSize(3);
    }

    @Test
    void rejectsBadPayloadsAndRespectsProviderCooldown() {
        for (var bad : List.of("<html>", "{}", "{\"docs\":[{\"title\":\"no key\"}]}")) {
            replies.add(new Reply(200,bad,0));
            assertThatThrownBy(() -> catalog.search(query("bad"))).isInstanceOfSatisfying(CatalogFailure.class,
                    error -> assertThat(error.status.value()).isEqualTo(502));
        }
        replies.add(new Reply(429,"",0));
        for (int i=0;i<2;i++) {
            assertThatThrownBy(() -> catalog.search(query("slow"))).isInstanceOfSatisfying(CatalogFailure.class,
                    error -> assertThat(error.status.value()).isEqualTo(503));
        }
        assertThat(requests).hasSize(4);
    }

    @Test
    void timeoutIsNotAnEmptySearch() {
        var slow = client(120,0);
        replies.add(new Reply(200,"{\"docs\":[]}",900));
        assertThatThrownBy(() -> slow.search(query("delayed"))).isInstanceOfSatisfying(CatalogFailure.class,
                error -> assertThat(error.status.value()).isEqualTo(504));
    }

    @Test
    void isbnAndDetailsStayAttachedToOneEdition() {
        String work = """
                {"docs":[{"key":"/works/OL1W","title":"Work","edition_count":9,"editions":{"docs":[
                  {"key":"/books/OL2M","title":"Edition","isbn":["9780441172719"],"ia":["../unsafe"]}
                ]}}]}
                """;
        replies.add(new Reply(200,work,0));
        replies.add(new Reply(200,work,0));
        replies.add(new Reply(200,"""
                {"key":"/works/OL1W","description":{"value":"A description."},"subjects":["Fiction"]}
                """,0));
        replies.add(new Reply(200,"""
                {"key":"/books/OL2M","publish_date":"1997","languages":[{"key":"/languages/eng"}],"number_of_pages":77}
                """,0));
        catalog.search(query("978-0-441-17271-9"));
        assertThat(requests.getFirst()).contains("isbn:\"9780441172719\"");
        var detail = catalog.details("OL1W","").data();
        assertThat(detail.description()).isEqualTo("A description.");
        assertThat(detail.subjects()).containsExactly("Fiction");
        assertThat(detail.book().edition().pages()).isEqualTo(77);
        assertThat(detail.book().edition().archiveId()).isNull();
        assertThat(detail.book().edition().languages()).containsExactly("eng");
        assertThat(catalog.details("OL1W","").cached()).isTrue();
        assertThat(requests).hasSize(4);
    }

    @Test
    void invalidInputDoesNotCallProvider() {
        assertThatThrownBy(() -> catalog.details("../url", "")).isInstanceOf(CatalogFailure.class);
        for (var bad : List.of(query(" "), query("x".repeat(121)),
                new BookProvider.Query("123","isbn","",null,"","oldest",1,12),
                new BookProvider.Query("test","all","",null,"","newest",0,25))) {
            assertThatThrownBy(() -> catalog.search(bad)).isInstanceOf(CatalogFailure.class);
        }
        assertThat(requests).isEmpty();
    }
}
