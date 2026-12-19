// Use private, path-style S3 objects directly from memory. Never stage uploads on Render's disk.
package com.arabicquest.service;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

@Component
public class S3LibraryStorage implements LibraryStorage {
    private final String bucket;
    private final S3Client client;

    public S3LibraryStorage(@Value("${LIBRARY_S3_ENDPOINT:}") String endpoint,
                            @Value("${LIBRARY_S3_BUCKET:}") String bucket,
                            @Value("${LIBRARY_S3_KEY:}") String key,
                            @Value("${LIBRARY_S3_SECRET:}") String secret,
                            @Value("${LIBRARY_S3_REGION:us-east-1}") String region) {
        this.bucket = bucket;
        if (Stream.of(endpoint, bucket, key, secret).anyMatch(String::isBlank)) {
            client = null;
            return;
        }
        URI uri = URI.create(endpoint);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Library storage needs a valid HTTPS endpoint.");
        }
        client = S3Client.builder().endpointOverride(uri).region(Region.of(region)).forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key, secret))).build();
    }

    @Override public boolean writable() { return client != null; }

    public void requireConfigured() {
        if (!writable()) throw new IllegalArgumentException("Library uploads are disabled. Configure library S3 storage first.");
    }

    @Override
    public void write(String key, String content) {
        requireConfigured();
        String path = "library-books/" + LibraryStorage.safeKey(key);
        String type = key.endsWith(".json") ? "application/json" : "text/html; charset=utf-8";
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_OBJECT_BYTES) throw new IllegalArgumentException("Library object too large.");
        client.putObject(b -> b.bucket(bucket).key(path).contentType(type), RequestBody.fromBytes(bytes));
    }

    @Override
    public String read(String key) {
        requireConfigured();
        String path = "library-books/" + LibraryStorage.safeKey(key);
        try (var stream = client.getObject(b -> b.bucket(bucket).key(path))) {
            return LibraryStorage.readUtf8(stream);
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to read library object.", ex);
        }
    }

    @PreDestroy
    void close() {
        if (client != null) client.close();
    }
}
