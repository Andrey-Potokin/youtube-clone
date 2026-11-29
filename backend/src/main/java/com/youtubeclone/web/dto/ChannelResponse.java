package com.youtubeclone.web.dto;

import java.util.UUID;

public record ChannelResponse(
        UUID id,
        String title,
        String slug,
        String description,
        String ownerDisplayName,
        long subscriberCount,
        boolean subscribed,
        boolean owner
) {
}