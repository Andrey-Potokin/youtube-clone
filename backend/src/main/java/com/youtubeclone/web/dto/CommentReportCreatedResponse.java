package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record CommentReportCreatedResponse(
        UUID id,
        UUID commentId,
        UUID videoId,
        String status,
        Instant createdAt
) {
}