package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.FeedPreferenceService;
import com.youtubeclone.service.ModerationService;
import com.youtubeclone.service.VideoEngagementService;
import com.youtubeclone.web.dto.CommentResponse;
import com.youtubeclone.web.dto.CreateCommentRequest;
import com.youtubeclone.web.dto.CreateReportRequest;
import com.youtubeclone.web.dto.LikeStateResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.ReportCreatedResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/videos/{videoId}")
public class VideoEngagementController {

    private final VideoEngagementService engagementService;
    private final ModerationService moderationService;
    private final FeedPreferenceService feedPreferenceService;

    public VideoEngagementController(
            VideoEngagementService engagementService,
            ModerationService moderationService,
            FeedPreferenceService feedPreferenceService
    ) {
        this.engagementService = engagementService;
        this.moderationService = moderationService;
        this.feedPreferenceService = feedPreferenceService;
    }

    @GetMapping("/like")
    LikeStateResponse getLikeState(@PathVariable UUID videoId) {
        return engagementService.getLikeState(videoId, SecurityUtils.currentUserId());
    }

    @PutMapping("/like")
    LikeStateResponse toggleLike(@PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return engagementService.toggleLike(userId, videoId);
    }

    @GetMapping("/comments")
    PagedResponse<CommentResponse> listComments(
            @PathVariable UUID videoId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        return engagementService.listComments(videoId, page, size, SecurityUtils.currentUserId());
    }

    @PostMapping("/comments")
    @ResponseStatus(HttpStatus.CREATED)
    CommentResponse addComment(
            @PathVariable UUID videoId,
            @Valid @RequestBody CreateCommentRequest request
    ) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return engagementService.addComment(userId, videoId, request);
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.CREATED)
    ReportCreatedResponse reportVideo(
            @PathVariable UUID videoId,
            @Valid @RequestBody CreateReportRequest request
    ) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return moderationService.createReport(userId, videoId, request);
    }

    @PostMapping("/not-interested")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hideFromFeed(@PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        feedPreferenceService.hideVideo(userId, videoId);
    }

    @DeleteMapping("/not-interested")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unhideFromFeed(@PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        feedPreferenceService.unhideVideo(userId, videoId);
    }

    @PostMapping("/block-channel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void blockChannelRecommendations(@PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        feedPreferenceService.blockChannelForUser(userId, videoId);
    }
}