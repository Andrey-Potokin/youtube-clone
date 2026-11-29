package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreatePlaylistRequest(
        @NotBlank @Size(max = 200) String title,
        String visibility
) {
    public String visibilityOrDefault() {
        return visibility != null && !visibility.isBlank() ? visibility.trim().toUpperCase() : "PUBLIC";
    }
}