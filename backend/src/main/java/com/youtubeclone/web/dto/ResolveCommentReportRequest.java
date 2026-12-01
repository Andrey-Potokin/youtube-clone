package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotBlank;

public record ResolveCommentReportRequest(
        @NotBlank String action,
        String resolutionNote
) {
}