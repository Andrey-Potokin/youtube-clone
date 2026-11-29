package com.youtubeclone.web.dto;

import java.util.UUID;

public record PlaylistSummaryResponse(
        UUID id,
        String title,
        String visibility,
        long videoCount
) {
}