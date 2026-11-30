package com.youtubeclone.web.dto;

import java.util.UUID;

public record ThumbnailUploadResponse(
        UUID videoId,
        String uploadUrl,
        String thumbnailKey,
        long expiresMinutes
) {
}