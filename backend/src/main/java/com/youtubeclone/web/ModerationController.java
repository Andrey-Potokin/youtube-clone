package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.ModerationService;
import com.youtubeclone.web.dto.HideCommentRequest;
import com.youtubeclone.web.dto.ModerateVideoRequest;
import com.youtubeclone.web.dto.ModerationCommentReportResponse;
import com.youtubeclone.web.dto.ModerationReportResponse;
import com.youtubeclone.web.dto.ModerationPendingVideoResponse;
import com.youtubeclone.web.dto.ModerationVideoResponse;
import com.youtubeclone.web.dto.PlaybackResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.ResolveCommentReportRequest;
import com.youtubeclone.web.dto.ResolveReportRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/moderation")
public class ModerationController {

    private final ModerationService moderationService;

    public ModerationController(ModerationService moderationService) {
        this.moderationService = moderationService;
    }

    @GetMapping("/videos")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    PagedResponse<ModerationVideoResponse> listPendingVideos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return moderationService.listPendingVideos(page, size);
    }

    @GetMapping("/videos/{videoId}")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    ModerationPendingVideoResponse getPendingVideo(@PathVariable UUID videoId) {
        return moderationService.getPendingVideo(videoId);
    }

    @GetMapping("/videos/{videoId}/playback")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    PlaybackResponse getPendingPlayback(@PathVariable UUID videoId) {
        return moderationService.getPendingPlayback(videoId);
    }

    @PatchMapping("/videos/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    void moderateVideo(@PathVariable UUID videoId, @Valid @RequestBody ModerateVideoRequest request) {
        UUID moderatorId = SecurityUtils.requireCurrentUserId();
        moderationService.moderateVideo(moderatorId, videoId, request);
    }

    @GetMapping("/reports")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    PagedResponse<ModerationReportResponse> listReports(
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return moderationService.listReports(status, page, size);
    }

    @PatchMapping("/reports/{reportId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    void resolveReport(@PathVariable UUID reportId, @Valid @RequestBody ResolveReportRequest request) {
        UUID moderatorId = SecurityUtils.requireCurrentUserId();
        moderationService.resolveReport(moderatorId, reportId, request);
    }

    @GetMapping("/comment-reports")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    PagedResponse<ModerationCommentReportResponse> listCommentReports(
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return moderationService.listCommentReports(status, page, size);
    }

    @PatchMapping("/comment-reports/{reportId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    void resolveCommentReport(@PathVariable UUID reportId, @Valid @RequestBody ResolveCommentReportRequest request) {
        UUID moderatorId = SecurityUtils.requireCurrentUserId();
        moderationService.resolveCommentReport(moderatorId, reportId, request);
    }

    @PatchMapping("/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    void hideComment(@PathVariable UUID commentId, @Valid @RequestBody HideCommentRequest request) {
        UUID moderatorId = SecurityUtils.requireCurrentUserId();
        moderationService.setCommentHidden(moderatorId, commentId, request.hidden());
    }
}