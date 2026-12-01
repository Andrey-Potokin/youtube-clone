package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ModerationPendingVideoResponse(
        UUID id,
        String title,
        String description,
        String status,
        String visibility,
        String channelTitle,
        String channelSlug,
        String thumbnailUrl,
        Instant createdAt
) {
}