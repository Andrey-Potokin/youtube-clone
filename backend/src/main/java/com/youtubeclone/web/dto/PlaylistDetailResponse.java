package com.youtubeclone.web.dto;

import java.util.List;
import java.util.UUID;

public record PlaylistDetailResponse(
        UUID id,
        String title,
        String visibility,
        String channelTitle,
        String channelSlug,
        boolean owner,
        List<VideoCardResponse> items
) {
}