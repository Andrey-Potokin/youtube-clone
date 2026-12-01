package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record VideoDetailResponse(
        UUID id,
        String title,
        String description,
        String visibility,
        String status,
        String channelTitle,
        String channelSlug,
        UUID channelId,
        String thumbnailUrl,
        long viewCount,
        long likeCount,
        Instant publishedAt,
        boolean owner,
        /** Сообщение модератора при отклонении — только для владельца и статуса REJECTED. */
        String moderationNote
) {
}