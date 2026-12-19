package com.luma.documents;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(DocumentSettings.class)
class DocumentConfiguration {
    @Bean
    @Profile("!prod")
    DocumentStorage localDocuments(DocumentSettings config) {
        return new FileStorage(config.directory().normalize());
    }

    @Bean
    @Profile("prod")
    S3Client documentClient(DocumentSettings config) {
        if (config.bucket() == null || config.bucket().isBlank() || config.region() == null || config.region().isBlank()) {
            throw new IllegalArgumentException("Set the document bucket and region");
        }
        var client = S3Client.builder().region(Region.of(config.region())).forcePathStyle(config.pathStyle())
                .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(4))
                        .socketTimeout(Duration.ofSeconds(15)))
                .overrideConfiguration(o -> o.apiCallTimeout(Duration.ofSeconds(40)));
        if (config.endpoint() != null && !config.endpoint().isBlank()) {
            var endpoint = URI.create(config.endpoint());
            if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null
                    || endpoint.getUserInfo() != null) {
                throw new IllegalArgumentException("Use an HTTPS endpoint without credentials");
            }
            client.endpointOverride(endpoint);
        }
        return client.build();
    }

    @Bean
    @Profile("prod")
    DocumentStorage remoteDocuments(S3Client client, DocumentSettings config) {
        return new S3Storage(client, config.bucket());
    }
}
