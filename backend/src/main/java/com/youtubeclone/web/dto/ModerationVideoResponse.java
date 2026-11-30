package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ModerationVideoResponse(
        UUID id,
        String title,
        String channelTitle,
        String channelSlug,
        String thumbnailUrl,
        String visibility,
        Instant createdAt
) {
}