package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResolveReportRequest(
        @NotBlank @Pattern(regexp = "HIDE_VIDEO|DISMISS") String action,
        @Size(max = 2000) String resolutionNote
) {
}