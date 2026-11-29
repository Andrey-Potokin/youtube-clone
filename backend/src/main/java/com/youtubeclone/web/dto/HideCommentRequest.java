package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotNull;

public record HideCommentRequest(
        @NotNull Boolean hidden
) {
}