package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AddPlaylistItemRequest(
        @NotNull UUID videoId
) {
}