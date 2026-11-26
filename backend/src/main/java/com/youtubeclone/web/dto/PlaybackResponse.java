package com.youtubeclone.web.dto;

import java.util.UUID;

public record PlaybackResponse(
        UUID videoId,
        String playbackUrl,
        String thumbnailUrl,
        long expiresInMinutes
) {
}