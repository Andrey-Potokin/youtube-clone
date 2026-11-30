package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ThumbnailUploadRequest(
        @NotBlank
        @Pattern(regexp = "image/jpeg|image/png")
        String contentType
) {
}