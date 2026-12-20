package com.luma;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** One ephemeral PostgreSQL per test JVM, shared across Spring contexts. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "luma.cors.allowed-origins=https://reader.example", "springdoc.api-docs.enabled=true",
        "luma.embedding.dimensions=3", "luma.research.enabled=false",
        "luma.research.global-questions=100", "luma.research.global-chunks=1000",
        "luma.documents.worker=false","luma.documents.directory=${java.io.tmpdir}/luma-tests-${random.uuid}"
})
public abstract class DatabaseTestSupport {
    protected static final String TEST_MODEL = "test:" + java.util.UUID.randomUUID();
    private static class Database {
        static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
                DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-bookworm")
                        .asCompatibleSubstituteFor("postgres"));

        static {
            POSTGRES.start();
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry properties) {
        properties.add("luma.embedding.model", () -> TEST_MODEL);
        String port = System.getProperty("luma.test.localPort");
        if (port != null) {
            // Explicit opt-in for an isolated local cluster on Docker-free workstations.
            int localPort = Integer.parseInt(port);
            properties.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + localPort + "/postgres");
            return;
        }
        PostgreSQLContainer db = Database.POSTGRES;
        properties.add("spring.datasource.url", db::getJdbcUrl);
        properties.add("spring.datasource.username", db::getUsername);
        properties.add("spring.datasource.password", db::getPassword);
    }
}
