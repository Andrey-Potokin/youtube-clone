package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.VideoService;
import com.youtubeclone.web.dto.InitiateUploadRequest;
import com.youtubeclone.web.dto.InitiateUploadResponse;
import com.youtubeclone.web.dto.ThumbnailUploadRequest;
import com.youtubeclone.web.dto.ThumbnailUploadResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.PlaybackResponse;
import com.youtubeclone.web.dto.VideoCardResponse;
import com.youtubeclone.web.dto.VideoDetailResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/videos")
public class VideoController {

    private final VideoService videoService;

    public VideoController(VideoService videoService) {
        this.videoService = videoService;
    }

    @PostMapping("/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    InitiateUploadResponse initiateUpload(@Valid @RequestBody InitiateUploadRequest request) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return videoService.initiateUpload(userId, request);
    }

    @PostMapping("/{videoId}/upload/complete")
    VideoDetailResponse completeUpload(@PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return videoService.completeUpload(userId, videoId);
    }

    @PostMapping("/{videoId}/thumbnail/upload")
    ThumbnailUploadResponse initiateThumbnailUpload(
            @PathVariable UUID videoId,
            @Valid @RequestBody ThumbnailUploadRequest request
    ) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return videoService.initiateThumbnailUpload(userId, videoId, request);
    }

    @PostMapping("/{videoId}/thumbnail/complete")
    VideoDetailResponse completeThumbnailUpload(@PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return videoService.completeThumbnailUpload(userId, videoId);
    }

    @GetMapping
    PagedResponse<VideoCardResponse> listFeed(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return videoService.listPublicFeed(page, size, SecurityUtils.currentUserId());
    }

    @GetMapping("/search")
    PagedResponse<VideoCardResponse> search(
            @RequestParam("q") String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return videoService.searchPublic(query, page, size, SecurityUtils.currentUserId());
    }

    @GetMapping("/{videoId}")
    VideoDetailResponse getVideo(@PathVariable UUID videoId) {
        return videoService.getVideo(videoId, SecurityUtils.currentUserId());
    }

    @GetMapping("/{videoId}/playback")
    PlaybackResponse playback(@PathVariable UUID videoId) {
        return videoService.getPlayback(videoId, SecurityUtils.currentUserId());
    }

    @PostMapping("/{videoId}/views")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recordView(@PathVariable UUID videoId) {
        videoService.recordView(videoId, SecurityUtils.currentUserId());
    }
}