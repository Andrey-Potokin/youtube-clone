package com.youtubeclone.storage;

import com.youtubeclone.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Service
public class ObjectStorageService {

    private static final Logger log = LoggerFactory.getLogger(ObjectStorageService.class);

    private final S3Client s3Client;
    private final String bucket;

    public ObjectStorageService(S3Client s3Client, AppProperties properties) {
        this.s3Client = s3Client;
        this.bucket = properties.minio().bucket();
    }

    public void ensureBucketExists() {
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            log.info("MinIO bucket '{}' exists", bucket);
        } catch (S3Exception e) {
            if (e.statusCode() == 404 || "NoSuchBucket".equals(e.awsErrorDetails().errorCode())) {
                s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
                log.info("Created MinIO bucket '{}'", bucket);
                return;
            }
            log.warn("MinIO bucket '{}' check failed: {}", bucket, e.getMessage());
        }
    }

    public String bucketName() {
        return bucket;
    }
}