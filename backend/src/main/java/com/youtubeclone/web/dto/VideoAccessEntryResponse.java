package com.youtubeclone.web.dto;

import java.time.Instant;
import java.util.UUID;

public record VideoAccessEntryResponse(
        UUID userId,
        String email,
        String displayName,
        Instant grantedAt
) {
}