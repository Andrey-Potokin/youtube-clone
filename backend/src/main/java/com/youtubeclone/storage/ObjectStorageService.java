package com.youtubeclone.storage;

import com.youtubeclone.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CORSConfiguration;
import software.amazon.awssdk.services.s3.model.CORSRule;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.PutBucketCorsRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

@Service
public class ObjectStorageService {

    private static final Logger log = LoggerFactory.getLogger(ObjectStorageService.class);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;
    private final Duration uploadPresignTtl;
    private final Duration playbackPresignTtl;

    public ObjectStorageService(
            S3Client s3Client,
            S3Presigner s3Presigner,
            AppProperties properties
    ) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.bucket = properties.minio().bucket();
        this.uploadPresignTtl = Duration.ofMinutes(properties.minio().presignUploadMinutes());
        this.playbackPresignTtl = Duration.ofMinutes(properties.minio().presignPlaybackMinutes());
    }

    public void ensureBucketExists() {
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            tryConfigureCors();
            log.info("MinIO bucket '{}' exists", bucket);
        } catch (S3Exception e) {
            if (e.statusCode() == 404 || "NoSuchBucket".equals(e.awsErrorDetails().errorCode())) {
                s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
                // MinIO не реализует PutBucketCors (501); CORS включён на стороне сервера по умолчанию.
                tryConfigureCors();
                log.info("Created MinIO bucket '{}'", bucket);
                return;
            }
            log.warn("MinIO bucket '{}' check failed: {}", bucket, e.getMessage());
        }
    }

    public String presignedPutUrl(String objectKey, String contentTypeHint) {
        // contentTypeHint валидируется в VideoService; метаданные объекта — заголовок PUT клиента.
        // Content-Type не включаем в подпись: браузер должен совпасть с заголовком PUT,
        // иначе MinIO отвечает 403 (часто application/octet-stream у файлов .mp4).
        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .build();
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .putObjectRequest(putRequest)
                .signatureDuration(uploadPresignTtl)
                .build();
        return s3Presigner.presignPutObject(presignRequest).url().toString();
    }

    public String presignedGetUrl(String objectKey) {
        GetObjectRequest getRequest = GetObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .build();
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .getObjectRequest(getRequest)
                .signatureDuration(playbackPresignTtl)
                .build();
        return s3Presigner.presignGetObject(presignRequest).url().toString();
    }

    public HeadObjectResponse headObject(String objectKey) {
        return s3Client.headObject(HeadObjectRequest.builder().bucket(bucket).key(objectKey).build());
    }

    public void downloadToFile(String objectKey, Path targetFile) {
        s3Client.getObject(
                GetObjectRequest.builder().bucket(bucket).key(objectKey).build(),
                targetFile
        );
    }

    public void uploadFile(String objectKey, Path sourceFile, String contentType) {
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(objectKey)
                        .contentType(contentType)
                        .build(),
                RequestBody.fromFile(sourceFile)
        );
    }

    public void uploadBytes(String objectKey, byte[] data, String contentType) {
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(objectKey)
                        .contentType(contentType)
                        .build(),
                RequestBody.fromBytes(data)
        );
    }

    public static String videoObjectKey(UUID videoId) {
        return "videos/" + videoId + "/source.mp4";
    }

    public static String thumbnailObjectKey(UUID videoId) {
        return "thumbnails/" + videoId + ".jpg";
    }

    public String bucketName() {
        return bucket;
    }

    private void tryConfigureCors() {
        try {
            configureCors();
        } catch (S3Exception e) {
            if (e.statusCode() == 501) {
                log.info("Bucket CORS API not supported by storage (MinIO uses server-default CORS)");
                return;
            }
            log.warn("Bucket CORS update failed: {}", e.getMessage());
        } catch (Exception e) {
            log.warn("Bucket CORS update failed: {}", e.getMessage());
        }
    }

    private void configureCors() {
        CORSRule rule = CORSRule.builder()
                .allowedMethods("GET", "PUT", "HEAD")
                .allowedOrigins("*")
                .allowedHeaders("*")
                .exposeHeaders("ETag", "Content-Length", "Accept-Ranges", "Content-Range")
                .maxAgeSeconds(3600)
                .build();
        s3Client.putBucketCors(PutBucketCorsRequest.builder()
                .bucket(bucket)
                .corsConfiguration(CORSConfiguration.builder().corsRules(rule).build())
                .build());
    }
}