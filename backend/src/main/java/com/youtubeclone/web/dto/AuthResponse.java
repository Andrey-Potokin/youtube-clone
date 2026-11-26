package com.youtubeclone.web.dto;

import java.util.List;
import java.util.UUID;

public record AuthResponse(
        String accessToken,
        UUID userId,
        String email,
        String displayName,
        List<String> roles
) {
}