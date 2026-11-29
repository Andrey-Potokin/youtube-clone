package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ModerationReportResponse(
        UUID id,
        UUID videoId,
        String videoTitle,
        String channelTitle,
        UUID reporterId,
        String reporterName,
        String reason,
        String status,
        Instant createdAt
) {
}