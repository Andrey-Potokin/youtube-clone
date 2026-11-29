package com.youtubeclone.web.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;

import java.util.List;

public record UpdateUserRolesRequest(
        @NotEmpty List<@Pattern(regexp = "USER|MODERATOR|ADMIN") String> roles
) {
}