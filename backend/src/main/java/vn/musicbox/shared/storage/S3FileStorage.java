package vn.musicbox.shared.storage;

import java.net.URI;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** File store over the AWS S3 SDK; switch providers by changing S3_ENDPOINT. The bucket is created on first write. */
@Component
@EnableConfigurationProperties(StorageProperties.class)
public class S3FileStorage implements FileStorage {

    private final S3Client s3;
    private final String bucket;
    private volatile boolean bucketReady;

    public S3FileStorage(StorageProperties props) {
        this.bucket = props.bucket();
        this.s3 = S3Client.builder()
                .endpointOverride(URI.create(props.endpoint()))
                .region(Region.of(props.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(props.accessKey(), props.secretKey())))
                .forcePathStyle(true)               // SeaweedFS and MinIO use path-style /bucket/key
                .httpClient(UrlConnectionHttpClient.create())
                .build();
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        ensureBucket();
        s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(bytes));
    }

    @Override
    public StoredFile get(String key) {
        try {
            ResponseBytes<GetObjectResponse> res = s3.getObjectAsBytes(b -> b.bucket(bucket).key(key));
            return new StoredFile(res.asByteArray(), res.response().contentType());
        } catch (NoSuchKeyException | NoSuchBucketException e) {
            throw new StoredFileNotFoundException(key);
        }
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(b -> b.bucket(bucket).key(key));
    }

    private void ensureBucket() {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (!bucketReady) {
                try {
                    s3.headBucket(b -> b.bucket(bucket));
                } catch (NoSuchBucketException e) {
                    s3.createBucket(b -> b.bucket(bucket));
                }
                bucketReady = true;
            }
        }
    }

    @PreDestroy
    void close() {
        s3.close();
    }
}
