package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record ReportCreatedResponse(
        UUID id,
        UUID videoId,
        String status,
        Instant createdAt
) {
}