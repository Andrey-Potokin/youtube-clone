package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.MeService;
import com.youtubeclone.web.dto.ChannelResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.SubscribedChannelResponse;
import com.youtubeclone.web.dto.UpdateChannelRequest;
import com.youtubeclone.web.dto.VideoCardResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final MeService meService;

    public MeController(MeService meService) {
        this.meService = meService;
    }

    @GetMapping("/channel")
    ChannelResponse myChannel() {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return meService.myChannel(userId);
    }

    @PatchMapping("/channel")
    ChannelResponse updateMyChannel(@Valid @RequestBody UpdateChannelRequest request) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return meService.updateMyChannel(userId, request);
    }

    @GetMapping("/subscriptions")
    List<SubscribedChannelResponse> subscriptions() {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return meService.listSubscriptions(userId);
    }

    @GetMapping("/videos/liked")
    PagedResponse<VideoCardResponse> likedVideos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return meService.likedVideos(userId, page, size);
    }

    @GetMapping("/videos/shared")
    PagedResponse<VideoCardResponse> sharedVideos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return meService.sharedVideos(userId, page, size);
    }
}