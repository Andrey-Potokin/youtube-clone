package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record VideoCardResponse(
        UUID id,
        String title,
        String description,
        String channelTitle,
        String channelSlug,
        String thumbnailUrl,
        long viewCount,
        long likeCount,
        Instant publishedAt,
        String status,
        String visibility,
        String moderationNote,
        long commentCount
) {
}