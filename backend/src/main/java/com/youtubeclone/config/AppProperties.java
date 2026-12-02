package com.youtubeclone.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String publicUrl,
        Jwt jwt,
        Minio minio,
        Worker worker,
        Moderation moderation
) {

    public record Moderation(boolean videoPreModerationEnabled) {
    }

    public record Jwt(String secret, long accessTtlMinutes, long refreshTtlDays) {
    }

    public record Minio(
            String endpoint,
            String publicEndpoint,
            String accessKey,
            String secretKey,
            String bucket,
            int presignUploadMinutes,
            int presignPlaybackMinutes
    ) {
    }

    public record Worker(long pollIntervalMs) {
    }
}