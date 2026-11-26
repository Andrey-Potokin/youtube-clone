package com.youtubeclone.web.dto;

import java.util.UUID;

public record InitiateUploadResponse(
        UUID videoId,
        String uploadUrl,
        String objectKey,
        long expiresInMinutes
) {
}