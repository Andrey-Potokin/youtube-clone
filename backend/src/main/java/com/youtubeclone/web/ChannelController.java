package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.ChannelService;
import com.youtubeclone.web.dto.ChannelResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.SubscriptionStateResponse;
import com.youtubeclone.web.dto.VideoCardResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import com.youtubeclone.service.FeedPreferenceService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.UUID;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/channels")
public class ChannelController {

    private final ChannelService channelService;
    private final FeedPreferenceService feedPreferenceService;

    public ChannelController(ChannelService channelService, FeedPreferenceService feedPreferenceService) {
        this.channelService = channelService;
        this.feedPreferenceService = feedPreferenceService;
    }

    @GetMapping("/{slug}")
    ChannelResponse getChannel(@PathVariable String slug) {
        return channelService.getChannel(slug, SecurityUtils.currentUserId());
    }

    @GetMapping("/{slug}/videos")
    PagedResponse<VideoCardResponse> listVideos(
            @PathVariable String slug,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return channelService.listChannelVideos(slug, page, size, SecurityUtils.currentUserId());
    }

    @GetMapping("/{slug}/subscription")
    SubscriptionStateResponse subscriptionState(@PathVariable String slug) {
        return channelService.getSubscriptionState(slug, SecurityUtils.currentUserId());
    }

    @PutMapping("/{slug}/subscription")
    SubscriptionStateResponse toggleSubscription(@PathVariable String slug) {
        return channelService.toggleSubscription(SecurityUtils.requireCurrentUserId(), slug);
    }

    @DeleteMapping("/{slug}/recommendation-block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unblockChannelRecommendations(@PathVariable String slug) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        feedPreferenceService.unblockChannel(userId, slug);
    }
}