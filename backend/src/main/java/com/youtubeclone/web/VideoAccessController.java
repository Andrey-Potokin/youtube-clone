package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.VideoAccessGrantService;
import com.youtubeclone.web.dto.VideoAccessEntryResponse;
import com.youtubeclone.web.dto.VideoAccessGrantRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/videos/{videoId}/access")
public class VideoAccessController {

    private final VideoAccessGrantService accessGrantService;

    public VideoAccessController(VideoAccessGrantService accessGrantService) {
        this.accessGrantService = accessGrantService;
    }

    @GetMapping
    List<VideoAccessEntryResponse> list(@PathVariable UUID videoId) {
        UUID ownerId = SecurityUtils.requireCurrentUserId();
        return accessGrantService.listGrants(ownerId, videoId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    VideoAccessEntryResponse grant(
            @PathVariable UUID videoId,
            @Valid @RequestBody VideoAccessGrantRequest request
    ) {
        UUID ownerId = SecurityUtils.requireCurrentUserId();
        return accessGrantService.grantByEmail(ownerId, videoId, request.email());
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID videoId, @PathVariable UUID userId) {
        UUID ownerId = SecurityUtils.requireCurrentUserId();
        accessGrantService.revoke(ownerId, videoId, userId);
    }
}