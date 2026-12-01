package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ModerationCommentReportResponse(
        UUID id,
        UUID commentId,
        UUID videoId,
        String videoTitle,
        String commentPreview,
        String commentAuthorName,
        UUID reporterId,
        String reporterName,
        String reason,
        String status,
        Instant createdAt
) {
}