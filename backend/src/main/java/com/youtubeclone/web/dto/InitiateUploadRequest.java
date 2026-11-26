package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InitiateUploadRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 5000) String description,
        @Pattern(regexp = "PUBLIC|PRIVATE|UNLISTED") String visibility,
        @NotBlank String contentType,
        @NotNull @Positive Long sizeBytes
) {
}