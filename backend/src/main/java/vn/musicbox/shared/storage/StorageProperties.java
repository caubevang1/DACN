package vn.musicbox.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** S3 connection; dev uses SeaweedFS (deploy/s3/s3.json). */
@ConfigurationProperties("musicbox.storage")
public record StorageProperties(String endpoint, String accessKey, String secretKey, String bucket, String region) {
}
