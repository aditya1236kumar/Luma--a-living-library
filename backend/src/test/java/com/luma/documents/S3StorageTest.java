package com.luma.documents;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.UUID;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import static org.assertj.core.api.Assertions.assertThat;

class S3StorageTest {
    @Test
    void sendsOnlyGeneratedKeysToAPathStyleEndpoint() throws Exception {
        var requests = new ArrayList<String>();
        UUID key = UUID.randomUUID();
        byte[] bytes = "test contents".getBytes();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                requests.add(exchange.getRequestMethod()+" "+exchange.getRequestURI().getPath());
                exchange.getRequestBody().readAllBytes();
                boolean read = "GET".equals(exchange.getRequestMethod());
                exchange.sendResponseHeaders(200,read ? bytes.length : -1);
                if (read) exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var client = S3Client.builder().credentialsProvider(AnonymousCredentialsProvider.create())
                .region(Region.US_EAST_1).forcePathStyle(true).httpClientBuilder(UrlConnectionHttpClient.builder())
                .endpointOverride(URI.create("http://127.0.0.1:"+server.getAddress().getPort())).build()) {
            var storage = new S3Storage(client,"test-bucket");
            storage.put(key,bytes);
            assertThat(storage.read(key,bytes.length)).isEqualTo(bytes);
            storage.delete(key);
            String path = " /test-bucket/documents/"+key;
            assertThat(requests).containsExactly("PUT"+path,"GET"+path,"DELETE"+path);
        } finally {
            server.stop(0);
        }
    }
}
