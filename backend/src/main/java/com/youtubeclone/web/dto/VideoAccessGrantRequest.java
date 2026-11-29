package com.youtubeclone.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record VideoAccessGrantRequest(
        @NotBlank @Email String email
) {
}