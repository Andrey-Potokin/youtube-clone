package com.youtubeclone.web.dto;

import java.util.List;
import java.util.UUID;

public record AdminUserResponse(
        UUID id,
        String email,
        String displayName,
        List<String> roles
) {
}