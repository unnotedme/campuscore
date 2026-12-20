package com.campuscore.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
public class StorageConfig {

    @Bean
    @ConditionalOnProperty(name = "campuscore.storage.type", havingValue = "filesystem")
    FileStorage filesystemStorage(@Value("${campuscore.storage.filesystem.root:./uploads}") String root) {
        Path base = Path.of(root).toAbsolutePath().normalize();
        return new FileStorage() {
            public boolean external() { return true; }

            public void put(String key, byte[] data, String contentType) {
                try {
                    Path p = resolve(key);
                    Files.createDirectories(p.getParent());
                    Files.write(p, data);
                } catch (IOException e) { throw new UncheckedIOException(e); }
            }

            public byte[] get(String key) {
                try { return Files.readAllBytes(resolve(key)); } catch (IOException e) { throw new UncheckedIOException(e); }
            }

            public void delete(String key) {
                try { Files.deleteIfExists(resolve(key)); } catch (IOException e) { throw new UncheckedIOException(e); }
            }

            private Path resolve(String key) {
                Path p = base.resolve(key).normalize();
                if (!p.startsWith(base)) throw new IllegalArgumentException("Bad storage key");
                return p;
            }
        };
    }

    /** Works with AWS S3 or any S3-compatible store (MinIO, R2) through campuscore.storage.s3.endpoint. */
    @Bean
    @ConditionalOnProperty(name = "campuscore.storage.type", havingValue = "s3")
    FileStorage s3Storage(@Value("${campuscore.storage.s3.bucket}") String bucket,
                          @Value("${campuscore.storage.s3.region:us-east-1}") String region,
                          @Value("${campuscore.storage.s3.endpoint:}") String endpoint) {
        var builder = S3Client.builder().region(Region.of(region)).httpClientBuilder(UrlConnectionHttpClient.builder());
        if (!endpoint.isBlank()) builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        S3Client s3 = builder.build();
        return new FileStorage() {
            public boolean external() { return true; }

            public void put(String key, byte[] data, String contentType) {
                s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(data));
            }

            public byte[] get(String key) {
                return s3.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray();
            }

            public void delete(String key) {
                s3.deleteObject(b -> b.bucket(bucket).key(key));
            }
        };
    }

    /** Default: bytes stay in the database row. */
    @Bean
    @ConditionalOnMissingBean(FileStorage.class)
    FileStorage databaseStorage() {
        return new FileStorage() {
            public boolean external() { return false; }
            public void put(String key, byte[] data, String contentType) { throw new UnsupportedOperationException(); }
            public byte[] get(String key) { throw new UnsupportedOperationException("Files are stored in the database"); }
            public void delete(String key) { }
        };
    }
}
