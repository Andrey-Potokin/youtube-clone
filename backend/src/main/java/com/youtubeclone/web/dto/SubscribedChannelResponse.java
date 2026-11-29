package com.youtubeclone.web.dto;

import java.util.UUID;

public record SubscribedChannelResponse(
        UUID id,
        String title,
        String slug
) {
}