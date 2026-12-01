package com.youtubeclone.service;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.channel.SubscriptionEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.domain.video.VideoLikeEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.SubscriptionRepository;
import com.youtubeclone.repository.VideoLikeRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.ChannelResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.SubscribedChannelResponse;
import com.youtubeclone.web.dto.UpdateChannelRequest;
import com.youtubeclone.web.dto.VideoCardResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class MeService {

    private final ChannelRepository channelRepository;
    private final VideoRepository videoRepository;
    private final VideoLikeRepository videoLikeRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final VideoService videoService;
    private final ChannelService channelService;
    private final VideoAccessService videoAccessService;
    private final FeedPreferenceService feedPreferenceService;

    public MeService(
            ChannelRepository channelRepository,
            VideoRepository videoRepository,
            VideoLikeRepository videoLikeRepository,
            SubscriptionRepository subscriptionRepository,
            VideoService videoService,
            ChannelService channelService,
            VideoAccessService videoAccessService,
            FeedPreferenceService feedPreferenceService
    ) {
        this.channelRepository = channelRepository;
        this.videoRepository = videoRepository;
        this.videoLikeRepository = videoLikeRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.videoService = videoService;
        this.channelService = channelService;
        this.videoAccessService = videoAccessService;
        this.feedPreferenceService = feedPreferenceService;
    }

    @Transactional(readOnly = true)
    public ChannelResponse myChannel(UUID userId) {
        ChannelEntity channel = channelRepository.findByUserId(userId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        return channelService.getChannel(channel.getSlug(), Optional.of(userId));
    }

    @Transactional
    public ChannelResponse updateMyChannel(UUID userId, UpdateChannelRequest request) {
        return channelService.updateOwnedChannel(userId, request);
    }

    @Transactional(readOnly = true)
    public List<SubscribedChannelResponse> listSubscriptions(UUID userId) {
        List<SubscriptionEntity> subs = subscriptionRepository.findBySubscriberIdOrderByCreatedAtDesc(userId);
        if (subs.isEmpty()) {
            return List.of();
        }
        List<UUID> channelIds = subs.stream().map(SubscriptionEntity::getChannelId).toList();
        Map<UUID, ChannelEntity> channels = channelRepository.findAllById(channelIds).stream()
                .collect(Collectors.toMap(ChannelEntity::getId, Function.identity()));
        List<SubscribedChannelResponse> result = new ArrayList<>();
        for (SubscriptionEntity sub : subs) {
            ChannelEntity channel = channels.get(sub.getChannelId());
            if (channel != null) {
                result.add(new SubscribedChannelResponse(channel.getId(), channel.getTitle(), channel.getSlug()));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public PagedResponse<VideoCardResponse> likedVideos(UUID userId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<VideoLikeEntity> likes = videoLikeRepository.findByUserIdOrderByCreatedAtDesc(
                userId,
                PageRequest.of(page, safeSize)
        );
        List<UUID> videoIds = likes.getContent().stream().map(VideoLikeEntity::getVideoId).toList();
        Map<UUID, VideoEntity> videos = videoRepository.findAllById(videoIds).stream()
                .collect(Collectors.toMap(VideoEntity::getId, Function.identity()));
        Optional<UUID> viewer = Optional.of(userId);
        List<VideoCardResponse> items = videoIds.stream()
                .map(videos::get)
                .filter(Objects::nonNull)
                .filter(v -> "READY".equals(v.getStatus()))
                .filter(v -> videoAccessService.canView(v, viewer))
                .filter(v -> !feedPreferenceService.isVideoHiddenForUser(userId, v.getId()))
                .filter(v -> !feedPreferenceService.isChannelBlockedForUser(userId, v.getChannelId()))
                .map(videoService::toCard)
                .toList();
        return new PagedResponse<>(
                items,
                page,
                safeSize,
                likes.getTotalElements(),
                likes.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<VideoCardResponse> sharedVideos(UUID userId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<VideoEntity> videos = videoRepository.findSharedWithUser(
                userId,
                PageRequest.of(page, safeSize)
        );
        var items = videos.getContent().stream().map(videoService::toCard).toList();
        return new PagedResponse<>(items, page, safeSize, videos.getTotalElements(), videos.getTotalPages());
    }
}