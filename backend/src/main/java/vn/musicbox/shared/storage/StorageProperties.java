package vn.musicbox.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Kết nối kho S3; dev dùng SeaweedFS (deploy/s3/s3.json). */
@ConfigurationProperties("musicbox.storage")
public record StorageProperties(String endpoint, String accessKey, String secretKey, String bucket, String region) {
}
