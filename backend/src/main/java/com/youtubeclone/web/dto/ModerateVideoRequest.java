package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ModerateVideoRequest(
        @NotBlank
        @Pattern(regexp = "APPROVE|REJECT")
        String action,
        @Size(max = 2000) String resolutionNote
) {
}