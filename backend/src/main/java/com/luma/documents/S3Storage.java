package com.luma.documents;

import java.io.IOException;
import java.util.UUID;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

record S3Storage(S3Client client, String bucket) implements DocumentStorage {
    private String path(UUID key) {
        return "documents/" + key;
    }

    public void put(UUID key, byte[] bytes) {
        client.putObject(r -> r.bucket(bucket).key(path(key)).contentType("application/octet-stream"),
                RequestBody.fromBytes(bytes));
    }

    public byte[] read(UUID key, int size) throws IOException {
        try (var input = client.getObject(r -> r.bucket(bucket).key(path(key)))) {
            if (input.response().contentLength() != size) {
                input.abort();
                throw new IOException("Stored size mismatch");
            }
            return input.readNBytes(size + 1);
        }
    }

    public void delete(UUID key) {
        client.deleteObject(r -> r.bucket(bucket).key(path(key)));
    }
}
