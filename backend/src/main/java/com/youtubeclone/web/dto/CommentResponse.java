package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(
        UUID id,
        UUID videoId,
        UUID authorId,
        String authorName,
        UUID parentId,
        String body,
        Instant createdAt
) {
}