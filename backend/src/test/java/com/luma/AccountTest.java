package com.luma;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.luma.auth.AccountProblem;
import com.luma.auth.AccountService;
import com.luma.books.discovery.BookProvider;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@TestPropertySource(properties = {"GOOGLE_CLIENT_ID=integration.invalid", "GOOGLE_CLIENT_SECRET=${random.uuid}",
        "management.health.mail.enabled=false"})
class AccountTest extends DatabaseTestSupport {
    @LocalServerPort int port;
    @Autowired JdbcTemplate sql;
    @Autowired AccountService accounts;
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired JsonMapper json;
    @MockitoBean JavaMailSender mail;
    @MockitoBean BookProvider provider;
    final LinkedBlockingQueue<SimpleMailMessage> inbox = new LinkedBlockingQueue<>();
    final HttpClient http = HttpClient.newHttpClient();
    final List<String> addresses = new ArrayList<>();
    final String password = UUID.randomUUID().toString();

    @BeforeEach
    void captureMail() {
        // Each test simulates an independent time window. All HTTP clients share loopback.
        org.springframework.test.util.ReflectionTestUtils.setField(context.getBean("authLimits"), "window", 0L);
        doAnswer(call -> {
            inbox.add(call.getArgument(0, SimpleMailMessage.class));
            return null;
        }).when(mail).send(any(SimpleMailMessage.class));
    }

    String address() {
        var value = UUID.randomUUID() + "@example.invalid";
        addresses.add(value);
        return value;
    }

    @AfterEach
    void cleanup() {
        for (var address : addresses) {
            sql.update("DELETE FROM account_tokens WHERE email=?", address);
            sql.update("DELETE FROM users WHERE email=?", address);
        }
    }

    String token(String email) throws Exception {
        var message = inbox.poll(5, TimeUnit.SECONDS);
        assertThat(message).isNotNull();
        assertThat(message.getTo()).containsExactly(email);
        assertThat(message.getText()).contains("http://localhost:5173/");
        return message.getText().split("#token=")[1].split("\\s")[0];
    }

    final class Browser {
        String cookie;
        String csrf;
        String email;

        HttpResponse<String> send(String method, String path, Object payload, int expected) throws Exception {
            var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + path));
            if (cookie != null) req.header("Cookie", cookie);
            if (csrf != null && !method.equals("GET")) req.header("X-CSRF-TOKEN", csrf);
            req.header("Content-Type", "application/json");
            var res = http.send(req.method(method, payload == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(res.statusCode()).as("%s %s", method, path).isEqualTo(expected);
            for (var header : res.headers().allValues("Set-Cookie")) {
                if (header.startsWith("LUMA_SESSION=")) {
                    assertThat(header).contains("HttpOnly", "SameSite=Lax");
                    cookie = header.split(";")[0];
                }
            }
            return res;
        }

        String get(String path, int expected) throws Exception {
            return send("GET", "v1/" + path, null, expected).body();
        }

        void refresh() throws Exception {
            csrf = json.readTree(get("auth/csrf", 200)).get("token").asString();
        }

        void post(String action, Object body, int expected) throws Exception {
            send("POST", "v1/" + action, body, expected);
        }

        void login(String email, String password) throws Exception {
            refresh();
            var original = cookie;
            post("auth/login", Map.of("email", email, "password", password), 204);
            assertThat(cookie).isNotEqualTo(original);
            refresh();
        }

        Browser register() throws Exception {
            refresh();
            email = address();
            post("auth/register", Map.of("email", email), 202);
            String code = token(email);
            var details = Map.of("displayName", "A reader", "token", code, "password", password);
            post("auth/verify", details, 201);
            post("auth/verify", details, 400);
            login(email, password);
            return this;
        }
    }

    @Test
    void libraryCursorAndEditionFilterRespectOwnerAndRoleChangesAreImmediate() throws Exception {
        var browser = new Browser().register();
        for (String key : List.of("9780441172719","9780441478125","9780375704024")) {
            browser.send("PUT","v1/me/library/"+key,Map.of("status","TO_READ","percent",0),204);
        }
        var one = json.readTree(browser.get("me/library?editionsOnly=true&size=1",200)).get(0);
        var later = json.readTree(browser.get("me/library?after="+one.get("cursor").asString(),200));
        assertThat(later.size()).isEqualTo(2);
        assertThat(later.toString()).doesNotContain(one.get("isbn").asString());
        assertThat(browser.get("me/library?q=Herbert",200)).contains("Dune").doesNotContain("Norwegian");
        browser.get("me/library?page=1&after="+one.get("cursor").asString(),400);
        var metrics = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/actuator/metrics"))
                .header("Cookie",browser.cookie).GET().build();
        assertThat(http.send(metrics,HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);
        sql.update("INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u,roles r WHERE email=? AND r.name='ADMIN'",browser.email);
        assertThat(http.send(metrics,HttpResponse.BodyHandlers.ofString()).body()).contains("cache.gets","http.server.requests");
    }

    @Test
    void analyticsRequiresAuthenticationAndValidatesZoneAndTargets() throws Exception {
        var browser = new Browser();
        browser.get("me/analytics",401);
        browser.register();
        browser.get("me/analytics?zone=Unknown",400);
        int year = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        var path = "v1/me/analytics/goals";
        browser.send("PUT",path,Map.of("year",year,"dailyMinutes",-1),400);
        browser.send("PUT",path,Map.of("year",year,"monthlyPages",0),400);
        browser.send("PUT",path,Map.of("year",year,"annualBooks",5),204);
        assertThat(browser.get("me/analytics",200)).contains("\"annualBooks\":5");
        assertThat(new Browser().register().get("me/analytics",200)).doesNotContain("\"annualBooks\":5");
    }

    @Test
    void preferencesArePrivateAndResetDoesNotEraseLibrary() throws Exception {
        var path = "me/recommendations";
        var reader = new Browser();
        reader.get(path, 401);
        reader.register();
        var other = new Browser().register();
        reader.send("PUT", "v1/me/library/9780441172719", Map.of("status","FINISHED","percent",100), 204);
        var settings = Map.of("history",true,"genres",List.of(" Fantasy ","fantasy"),"authors",List.of("A Writer"));
        reader.send("PUT", "v1/"+path, settings, 204);
        reader.post(path+"/dismiss", Map.of("keys", List.of("OL12W","work:title|author")), 204);
        reader.post(path+"/dismiss", Map.of("keys", List.of("OL12W")), 204);
        reader.post(path+"/dismiss", Map.of("keys", List.of("BAD")), 400);
        reader.send("PUT", "v1/"+path, Map.of("history",true,"genres",List.of(" "),"authors",List.of()), 400);
        reader.send("PUT", "v1/"+path, settings, 204);
        assertThat(reader.get(path, 200)).containsOnlyOnce("OL12W").contains("A Writer","Fantasy").doesNotContain("fantasy");
        assertThat(other.get(path, 200)).doesNotContain("OL12W","A Writer","Fantasy");
        reader.send("DELETE","v1/"+path,null,204);
        assertThat(reader.get(path, 200)).contains("\"history\":false").doesNotContain("OL12W","A Writer","Fantasy");
        assertThat(reader.get("me/library", 200)).contains("9780441172719","FINISHED");
        assertThat(other.get(path, 200)).contains("\"history\":true");
    }

    @Test
    void publicDiscoveryAndOwnerScopedWorkWithoutIsbn() throws Exception {
        String id = "OL" + Math.abs((long) UUID.randomUUID().hashCode()) + "W";
        var browser = new Browser();
        var work = new BookProvider.Work(id, "Discovery fixture", List.of("Test writer"), 2004, 95, 1,
                List.of("eng"), new BookProvider.Edition(null,null,null,null,null,null,List.of(),null), List.of(), List.of("Subject fixture", "subject fixture"));
        when(provider.name()).thenReturn("openlibrary");
        when(provider.validId(id)).thenReturn(true);
        when(provider.search(any())).thenReturn(new BookProvider.Results(List.of(work), 1L, true));
        when(provider.details(id, "")).thenReturn(new BookProvider.Details(work, "Test", List.of(), false));
        assertThat(browser.get("books?q=fixture&field=title", 200)).contains(id, "exact");
        assertThat(browser.get("suggestions?q=fixture", 200)).contains(id);
        assertThat(browser.get("books/" + id, 200)).contains("Discovery fixture");
        browser.get("books?limit=80&q=test", 400);
        browser.get("books?q=fixture&field=invalid", 400);
        browser.register();
        String path = "v1/me/library/" + id;
        try {
            browser.send("PUT", path, Map.of("status", "READING", "percent", 30), 204);
            assertThat(browser.get("me/library", 200)).contains(id, "Discovery fixture", "Test writer", "Subject fixture");
            assertThat(browser.get("me/library?editionsOnly=true", 200)).isEqualTo("[]");
            browser.send("PUT", path, Map.of("status", "FINISHED", "percent", 100, "version", 0), 204);
            browser.send("DELETE", path + "?version=1", null, 204);
        } finally {
            sql.update("DELETE FROM users WHERE email=?", browser.email);
            var author = sql.queryForList("""
                    SELECT author_id FROM book_authors ba JOIN books b ON ba.book_id=b.id
                    WHERE b.provider='openlibrary' AND b.external_id=?
                    """, UUID.class, id);
            sql.update("DELETE FROM books WHERE provider='openlibrary' AND external_id=?", id);
            sql.update("DELETE FROM categories c WHERE name=? AND NOT EXISTS (SELECT 1 FROM book_categories WHERE category_id=c.id)", "Subject fixture");
            author.forEach(key -> sql.update("DELETE FROM authors WHERE id=?", key));
        }
    }

    @Test
    void registrationSessionRecoveryAndDeletion() throws Exception {
        var browser = new Browser();
        browser.get("me", 401);
        browser.post("auth/register", Map.of("email", address()), 403);
        browser.register();
        assertThat(browser.get("me", 200)).contains(browser.email, "USER").doesNotContain(password, "hash");
        assertThat(sql.queryForObject("SELECT password_hash FROM users WHERE email=?", String.class, browser.email))
                .startsWith("{pbkdf2-sha256-v1}").doesNotContain(password);
        browser.send("PATCH", "v1/me", Map.of("displayName", "Edited", "roles", List.of("ADMIN")), 200);
        assertThat(browser.get("me", 200)).contains("Edited").doesNotContain("ADMIN");
        browser.post("auth/register", Map.of("email", browser.email), 202);
        browser.post("auth/forgot", Map.of("email", address()), 202);
        assertThat(inbox.poll(150, TimeUnit.MILLISECONDS)).isNull();
        browser.post("auth/forgot", Map.of("email", browser.email), 202);
        String code = token(browser.email);
        String updated = UUID.randomUUID().toString();
        var reset = Map.of("password", updated, "token", code);
        browser.post("auth/reset", reset, 204);
        browser.post("auth/reset", reset, 403);
        browser.get("me", 401);
        browser.refresh();
        browser.post("auth/reset", reset, 400);
        browser.post("auth/login", Map.of("email", browser.email, "password", password), 401);
        browser.login(browser.email, updated);
        var second = new Browser();
        second.login(browser.email, updated);
        browser.post("auth/logout", null, 204);
        browser.get("me", 401);
        second.post("me/deletion-link", null, 202);
        second.send("DELETE", "v1/me", Map.of("token", token(browser.email)), 204);
        second.get("me", 401);
        assertThat(sql.queryForObject("SELECT count(*) FROM users WHERE email=?", Integer.class, browser.email)).isZero();
    }

    @Test
    void libraryRejectsInconsistentProgressAndDuplicateLabels() throws Exception {
        var reader = new Browser().register();
        String path = "v1/me/library/9780441172719";
        for (var invalid : List.of(
                Map.of("status","READING","percent",100),
                Map.of("status","TO_READ","percent",1),
                Map.of("status","FINISHED","percent",90),
                Map.of("status","ON_HOLD","percent",0,"currentPage",-1,"totalPages",10),
                Map.of("status","READING","percent",50,"currentPage",3,"totalPages",10),
                Map.of("status","READING","percent",50,"totalPages",0),
                Map.of("status","FINISHED","percent",100,"startedOn","2024-02-02","completedOn","2024-01-01"),
                Map.of("status","READING","percent",70,"rating",6),
                Map.of("status","DROPPED","percent",70,"tags", List.of("Art"," art ")))) {
            reader.send("PUT", path, invalid, 400);
        }
        assertThat(reader.get("me/library", 200)).isEqualTo("[]");
    }

    @Test
    void customShelvesProgressAndJournalSurviveStatusChanges() throws Exception {
        var reader = new Browser().register();
        String base = "v1/me/library";
        String path = base + "/9780441172719";
        reader.send("POST", base + "/shelves", Map.of("name","Favorites"),400);
        var shelf = reader.send("POST", base + "/shelves", Map.of("name","Summer"),201);
        var id = json.readTree(shelf.body()).get("id").asString();
        reader.send("POST", base + "/shelves", Map.of("name"," summer "),409);
        String resource = base + "/shelves/" + id + "?version=";
        reader.send("PUT", resource + "0", Map.of("name","Winter"),200);
        reader.send("PUT", base + "/organization/view?view=LIST", null,204);
        assertThat(reader.get("me/library/organization",200)).contains("LIST","Winter");
        var entry = new java.util.HashMap<String,Object>(Map.of("status","ON_HOLD","percent",33,
                "currentPage",1,"totalPages",3,"tags",List.of("Fiction"),"shelfIds",List.of(id),
                "favorite",true,"rating",5,"review","My review","startedOn","2024-02-01"));
        reader.send("PUT", path, entry,204);
        assertThat(reader.get("me/library?favorites=true&tag=fiction&q=Dune&shelf=" + id,200))
                .contains("My review","ON_HOLD","Fiction");
        assertThat(reader.get("me/library?size=1&page=1",200)).isEqualTo("[]");
        entry.put("status","FINISHED");
        entry.put("completedOn","2024-03-01");
        entry.put("percent",100);
        entry.put("currentPage",3);
        entry.put("version",0);
        reader.send("PUT", path, entry,204);
        reader.send("PUT", path, entry,409);
        reader.send("DELETE", resource + "0",null,409);
        reader.send("DELETE", resource + "1",null,204);
        assertThat(reader.get("me/library",200)).contains("FINISHED","2024-03-01").doesNotContain(id);
        String journal = path + "/journal/";
        reader.send("POST", journal+"bookmarks",Map.of("pageNumber",4),400);
        reader.send("POST", journal+"bookmarks",Map.of("pageNumber",2),201);
        reader.send("POST", journal+"bookmarks",Map.of("pageNumber",2),409);
        var session = Map.of("startedAt","2024-02-01T10:00:00Z","endedAt","2024-02-01T11:00:00Z");
        reader.send("POST", journal+"sessions",session,201);
        reader.send("POST", journal+"sessions",session,409);
        reader.send("POST", journal+"sessions",Map.of("startedAt",session.get("startedAt"),
                "endedAt",session.get("endedAt"),"pagesRead",0),400);
        reader.send("POST", journal+"sessions",Map.of("startedAt",session.get("endedAt"),
                "endedAt",session.get("startedAt")),400);
        reader.send("DELETE",path+"?version=1",null,204);
        reader.send("PUT",path,Map.of("status","TO_READ","percent",0),204);
        assertThat(reader.send("GET",journal+"sessions",null,200).body()).isEqualTo("[]");
        assertThat(reader.send("GET",journal+"bookmarks",null,200).body()).isEqualTo("[]");
        assertThat(reader.get("me/library",200)).doesNotContain("My review","Fiction");
    }

    @Test
    void administratorCannotReadAnotherReadersData() throws Exception {
        var owner = new Browser().register();
        var other = new Browser().register();
        other.get("admin/roles", 403);
        var privateFile = "v1/me/documents/";
        var boundary = "test" + UUID.randomUUID();
        var form = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"example.txt\""
                + "\r\nContent-Type: text/plain\r\n\r\nPrivate upload\r\n--" + boundary + "--\r\n";
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                + "/api/v1/me/documents?rights=OWNED")).header("Cookie", owner.cookie)
                .header("X-CSRF-TOKEN", owner.csrf).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        var uploaded = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(uploaded.statusCode()).isEqualTo(202);
        assertThat(uploaded.body()).contains("PENDING").doesNotContain("storageKey","checksum","Private upload");
        var doc = json.readTree(uploaded.body());
        var fileUrl = privateFile + doc.get("id").asString();
        var revision = "?version=" + doc.get("version").asLong();
        other.send("GET", fileUrl + "/chunks", null, 404);
        other.send("DELETE", fileUrl + revision, null, 404);
        other.send("POST", fileUrl + "/retry" + revision, null, 404);
        other.send("PUT", fileUrl, Map.of("label","Foreign","folder","","version",0),404);
        assertThat(other.get("me/documents",200)).doesNotContain("example.txt");
        owner.send("DELETE", fileUrl + revision, null, 202);
        sql.update("""
                INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r
                WHERE u.email=? AND r.name='ADMIN'
                """, other.email);
        assertThat(other.get("admin/roles", 200)).contains("ADMIN", "USER");
        var id = sql.queryForObject("SELECT id FROM users WHERE email=?", UUID.class, owner.email);
        var book = sql.queryForObject("SELECT book_id FROM book_editions WHERE isbn='9780441172719'", UUID.class);
        var path = "v1/me/library/9780441172719";
        owner.send("PUT", path, Map.of("status", "READING", "percent", 42), 204);
        owner.send("PUT", path, Map.of("status", "READING", "percent", 43), 409);
        other.send("DELETE", path + "?version=0", null, 404);
        assertThat(other.get("me/library", 200)).isEqualTo("[]");
        assertThat(owner.get("me/library", 200)).contains("42");
        var resources = Map.of(
                "bookshelves", sql.queryForObject("INSERT INTO bookshelves(user_id,name) VALUES (?,'Test') RETURNING id",
                        UUID.class, id),
                "notes", sql.queryForObject("INSERT INTO notes(user_id,book_id,body) VALUES (?,?,'Test') RETURNING id",
                        UUID.class, id, book),
                "documents", sql.queryForObject("""
                        INSERT INTO documents(user_id,display_name,storage_key,size_bytes,rights_basis,status)
                        VALUES (?,'Test',?,10,'OWNED','PENDING') RETURNING id
                        """, UUID.class, id, UUID.randomUUID().toString()),
                "conversations", sql.queryForObject("INSERT INTO chat_conversations(user_id,title) VALUES (?,'Test') RETURNING id",
                        UUID.class, id),
                "history", sql.queryForObject("""
                        INSERT INTO reading_sessions(progress_id,started_at,ended_at)
                        SELECT id, now()-interval '1 minute', now() FROM reading_progress WHERE user_id=? RETURNING id
                        """, UUID.class, id));
        for (var resource : resources.entrySet()) {
            var url = "me/" + resource.getKey() + "/" + resource.getValue();
            assertThat(owner.get(url, 200)).contains(resource.getValue().toString());
            assertThat(other.get(url, 404)).contains("NOT_FOUND", "traceId").doesNotContain("Test");
            new Browser().get(url, 401);
        }
        var shelfPath = "v1/me/library/shelves/" + resources.get("bookshelves") + "?version=0";
        other.send("DELETE", shelfPath, null,404);
        other.send("PUT", path, Map.of("status","READING","percent",15,
                "shelfIds",List.of(resources.get("bookshelves"))),404);
        assertThat(other.get("me/library",200)).isEqualTo("[]");
        other.send("PUT", path, Map.of("status","READING","percent",15),204);
        var notes = path + "/journal/notes";
        var note = notes + "/" + resources.get("notes") + "?version=";
        other.send("PUT",note+"0",Map.of("body","Changed"),404);
        other.send("DELETE",note+"0",null,404);
        assertThat(other.send("GET",notes,null,200).body()).isEqualTo("[]");
        owner.send("PUT",note+"0",Map.of("body","Edited"),200);
        assertThat(owner.send("GET",notes,null,200).body()).contains("Edited");
        owner.send("DELETE",note+"0",null,409);
        owner.send("DELETE",note+"1",null,204);
        owner.send("POST",notes,Map.of("body","Private"),201);
        owner.post("me/deletion-link", null, 202);
        String code = token(owner.email);
        other.send("DELETE", "v1/me", Map.of("token", code), 400);
        owner.send("DELETE", "v1/me", Map.of("token", code), 204);
        assertThat(sql.queryForObject("SELECT count(*) FROM notes WHERE user_id=?", Integer.class, id)).isZero();
        sql.update("""
                DELETE FROM user_roles WHERE user_id=(SELECT id FROM users WHERE email=?)
                AND role_id=(SELECT id FROM roles WHERE name='ADMIN')
                """, other.email);
        other.get("admin/roles", 403);
        other.get("me", 200);
    }

    @Test
    void expiredTokensAndExcessRequestsFail() throws Exception {
        var client = new Browser();
        client.refresh();
        var address = address();
        client.post("auth/register", Map.of("email", address), 202);
        String code = token(address);
        sql.update("""
                UPDATE account_tokens SET created_at=now()-interval '20 minutes',expires_at=now()-interval '1 minute'
                WHERE email=?
                """, address);
        client.post("auth/verify", Map.of("token", code, "displayName", "Test", "password", password), 400);
        for (int i = 0; i < 5; i++) client.post("auth/forgot", Map.of("email", address), 202);
        client.post("auth/forgot", Map.of("email", address), 429);
        client.post("auth/login", Map.of("email", "invalid", "password", ""), 400);
        var method = client.send("POST", "v1/health", null, 405);
        assertThat(method.body()).contains("METHOD_NOT_ALLOWED");
        assertThat(method.headers().firstValue("allow").orElseThrow()).contains("GET");
    }

    @Test
    void googleUsesVerifiedSubjectAndNeverSilentlyLinksByEmail() throws Exception {
        var client = new Browser();
        var redirect = client.send("GET", "oauth2/authorization/google", null, 302);
        assertThat(redirect.headers().firstValue("location").orElseThrow())
                .contains("accounts.google.com", "state=", "nonce=", "openid");
        String email = address();
        String subject = UUID.randomUUID().toString();
        assertThatThrownBy(() -> accounts.google(subject, email, false, "Name")).isInstanceOf(AccountProblem.class);
        accounts.google(subject, email, true, "Name");
        accounts.google(subject, email, true, "Name");
        assertThatThrownBy(() -> accounts.google("other", email, true, "Name")).isInstanceOf(AccountProblem.class);
        assertThatThrownBy(() -> accounts.google(subject, address(), true, "Name")).isInstanceOf(AccountProblem.class);
    }
}
