package com.luma;

import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariDataSource;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.IntFunction;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt in only on a disposable PostgreSQL cluster with pg_stat_statements preloaded. */
@EnabledIfSystemProperty(named="luma.benchmark", matches="true")
class PerformanceTest extends DatabaseTestSupport {
    static final AtomicInteger upstream = new AtomicInteger();
    static HttpServer mock;
    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry registry) throws Exception {
        mock = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        mock.createContext("/search.json", exchange -> {
            upstream.incrementAndGet();
            try { Thread.sleep(40); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            byte[] bytes = """
                    {"numFound":1,"numFoundExact":true,"docs":[{"key":"OL1W","title":"Benchmark fixture"}]}
                    """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try(exchange) {
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        mock.start();
        registry.add("luma.catalog.base-url", () -> "http://127.0.0.1:"+mock.getAddress().getPort());
        registry.add("luma.catalog.contact", () -> "benchmark@example.invalid");
        registry.add("luma.research.worker", () -> "false");
        registry.add("server.address", () -> "127.0.0.1");
    }
    @AfterAll static void close() { if(mock!=null) mock.stop(0); }

    @LocalServerPort int port;
    @Autowired JdbcTemplate sql;
    @Autowired DataSource datasource;
    @Autowired PasswordEncoder encoder;
    @Autowired JsonMapper json;
    final UUID owner = UUID.randomUUID();
    final String prefix = "fixture-"+owner+"-";
    final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    final HttpClient guest = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1/"+path))
                .timeout(Duration.ofSeconds(15));
    }

    void fixture() throws Exception {
        String password=UUID.randomUUID().toString(), email=owner+"@example.invalid";
        sql.update("INSERT INTO users(id,email,display_name,email_verified_at,password_hash) VALUES (?,?,'Fixture',now(),?)",
                owner,email,encoder.encode(password));
        sql.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE name IN ('USER','ADMIN')",owner);
        sql.update("""
                INSERT INTO books(title,provider,external_id)
                SELECT 'Benchmark '||i,?,'OL'||(900000+i)||'W' FROM generate_series(1,1200) i
                """,prefix);
        sql.update("""
                INSERT INTO reading_progress(user_id,book_id,status,percent,completed_on,favorite)
                SELECT ?,id,'FINISHED',100,date '2026-01-01'+(row_number() over(order by external_id)::int%300),true
                FROM books WHERE provider=?
                """,owner,prefix);
        sql.update("""
                INSERT INTO reading_sessions(progress_id,started_at,ended_at,pages_read)
                SELECT id,completed_on::timestamp AT TIME ZONE 'UTC', (completed_on+time '00:15') AT TIME ZONE 'UTC',5
                FROM reading_progress WHERE user_id=?
                """,owner);
        sql.update("INSERT INTO ratings(user_id,book_id,stars) SELECT user_id,book_id,4 FROM reading_progress WHERE user_id=?",owner);
        sql.update("INSERT INTO reading_tags(progress_id,label) SELECT id,'research' FROM reading_progress WHERE user_id=?",owner);
        for (String table:List.of("books","reading_progress","reading_sessions","ratings","reading_tags")) sql.execute("ANALYZE "+table);
        var csrf=client.send(request("auth/csrf").GET().build(),HttpResponse.BodyHandlers.ofString());
        var login=request("auth/login").header("X-CSRF-TOKEN",json.readTree(csrf.body()).get("token").asString())
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(
                        json.writeValueAsString(Map.of("email",email,"password",password)))).build();
        assertThat(client.send(login,HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
    }

    record Stats(long count,double ms) {}
    Stats stats(){
        return sql.queryForObject("""
                SELECT coalesce(sum(calls),0),coalesce(sum(total_exec_time),0)
                FROM pg_stat_statements WHERE dbid=(SELECT oid FROM pg_database WHERE datname=current_database())
                AND toplevel AND query ~* '^\\s*(select|with|update|insert|delete)'
                AND query NOT ILIKE '%pg_stat_statements%'
                """,(r,i)->new Stats(r.getLong(1),r.getDouble(2)));
    }
    record Result(String name,int requests,int workers,double averageMs,double p95Ms,double requestsPerSecond,
                  int errors,int hits,int providerCalls,long queries,double sqlMs,long sampledHeapBytes,int peakActive) {}

    Result run(String name,int n,int workers,IntFunction<String> path) throws Exception {
        var pool=datasource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
        var errors=new AtomicInteger();
        var hits=new AtomicInteger();
        var next=new AtomicInteger();
        var heap=new AtomicLong();
        var active=new AtomicInteger();
        var samples=new long[n];
        var before=stats();
        int calls=upstream.get();
        long start=System.nanoTime();
        try(var executor=Executors.newFixedThreadPool(workers)){
            var futures=new ArrayList<Future<?>>();
            for(int worker=0;worker<workers;worker++) futures.add(executor.submit(()->{
                for(int i=next.getAndIncrement();i<n;i=next.getAndIncrement()){
                    String url=path.apply(i);
                    boolean publicQuery=url.startsWith("books?");
                    long begin=System.nanoTime();
                    try{
                        var response=(publicQuery?guest:client).send(request(url).GET().build(),HttpResponse.BodyHandlers.ofString());
                        samples[i]=System.nanoTime()-begin;
                        String body=response.body();
                        boolean valid=publicQuery?body.contains("Benchmark fixture"):
                                url.startsWith("me/library")?body.contains("Benchmark "):
                                url.startsWith("me/analytics")?body.contains("\"sessions\":1200"):body.contains("Fixture");
                        if(response.statusCode()!=200 || !valid) errors.incrementAndGet();
                        if(publicQuery && body.contains("\"cached\":true")) hits.incrementAndGet();
                    }catch(Exception failed){samples[i]=System.nanoTime()-begin;errors.incrementAndGet();}
                    var runtime=Runtime.getRuntime();
                    heap.accumulateAndGet(runtime.totalMemory()-runtime.freeMemory(),Math::max);
                    active.accumulateAndGet(pool.getActiveConnections(),Math::max);
                }
            }));
            for(var task:futures)task.get();
        }
        double elapsed=(System.nanoTime()-start)/1e9;
        var after=stats();
        Arrays.sort(samples);
        return new Result(name,n,workers,Arrays.stream(samples).average().orElseThrow()/1e6,
                samples[(int)Math.ceil(n*0.95)-1]/1e6,n/elapsed,errors.get(),hits.get(),upstream.get()-calls,
                after.count()-before.count(),after.ms()-before.ms(),heap.get(),active.get());
    }

    @Test void localHttp() throws Exception {
        sql.execute("CREATE EXTENSION IF NOT EXISTS pg_stat_statements");
        stats();
        try{
            fixture();
            var results=new ArrayList<Result>();
            for(String path:List.of("me","me/library?page=0&size=100","me/library?page=10&size=100","me/analytics?zone=UTC")){
                assertThat(run("warmup",12,4,i->path).errors()).isZero();
                results.add(run(path,80,4,i->path));
            }
            assertThat(run("warmup",4,1,i->"books?q=warm").errors()).isZero();
            results.add(run("catalog",40,1,i->"books?q=fixture"+(i%4)));
            Files.writeString(Path.of("target/performance.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(results));
            assertThat(results).allMatch(r->r.errors()==0);
            assertThat(results.getLast().hits()).isEqualTo(36);
        } finally {
            sql.update("DELETE FROM users WHERE id=?",owner);
            sql.update("DELETE FROM books WHERE provider=?",prefix);
        }
    }
}
