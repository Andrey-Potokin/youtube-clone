package com.youtubeclone.security;

import com.youtubeclone.service.ServiceException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<UUID> currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof UUID userId) {
            return Optional.of(userId);
        }
        return Optional.empty();
    }

    public static UUID requireCurrentUserId() {
        return currentUserId()
                .orElseThrow(() -> new ServiceException(HttpStatus.UNAUTHORIZED, "Требуется вход"));
    }
}