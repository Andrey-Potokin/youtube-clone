package com.youtubeclone.service;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.channel.SubscriptionEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.CommentRepository;
import com.youtubeclone.repository.SubscriptionRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.ChannelResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.SubscriptionStateResponse;
import com.youtubeclone.web.dto.UpdateChannelRequest;
import com.youtubeclone.web.dto.VideoCardResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ChannelService {

    private final ChannelRepository channelRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;
    private final VideoRepository videoRepository;
    private final CommentRepository commentRepository;
    private final VideoService videoService;

    public ChannelService(
            ChannelRepository channelRepository,
            SubscriptionRepository subscriptionRepository,
            UserRepository userRepository,
            VideoRepository videoRepository,
            CommentRepository commentRepository,
            VideoService videoService
    ) {
        this.channelRepository = channelRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.userRepository = userRepository;
        this.videoRepository = videoRepository;
        this.commentRepository = commentRepository;
        this.videoService = videoService;
    }

    @Transactional(readOnly = true)
    public ChannelResponse getChannel(String slug, Optional<UUID> viewerId) {
        ChannelEntity channel = loadChannel(slug);
        return toChannelResponse(channel, viewerId);
    }

    @Transactional(readOnly = true)
    public PagedResponse<VideoCardResponse> listChannelVideos(String slug, int page, int size, Optional<UUID> viewerId) {
        ChannelEntity channel = loadChannel(slug);
        int safeSize = Math.min(Math.max(size, 1), 50);
        boolean owner = viewerId.map(id -> channel.getUserId().equals(id)).orElse(false);
        Page<VideoEntity> videos = owner
                ? videoRepository.findOwnerChannelVideos(channel.getId(), PageRequest.of(page, safeSize))
                : videoRepository.findPublicChannelVideos(
                        channel.getId(),
                        viewerId.orElse(null),
                        PageRequest.of(page, safeSize)
                );
        List<VideoEntity> videoList = videos.getContent();
        if (owner) {
            Map<UUID, Long> commentCounts = commentCountsByVideoIds(videoList);
            var items = videoList.stream()
                    .map(v -> videoService.toCard(
                            v,
                            v.getModerationNote(),
                            commentCounts.getOrDefault(v.getId(), 0L)))
                    .toList();
            return new PagedResponse<>(items, page, safeSize, videos.getTotalElements(), videos.getTotalPages());
        }
        Map<UUID, Long> commentCounts = commentCountsByVideoIds(videoList);
        var items = videoList.stream()
                .map(v -> videoService.toCard(v, null, commentCounts.getOrDefault(v.getId(), 0L)))
                .toList();
        return new PagedResponse<>(items, page, safeSize, videos.getTotalElements(), videos.getTotalPages());
    }

    private Map<UUID, Long> commentCountsByVideoIds(List<VideoEntity> videos) {
        if (videos.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = videos.stream().map(VideoEntity::getId).toList();
        return commentRepository.countVisibleByVideoIds(ids).stream()
                .collect(Collectors.toMap(CommentRepository.CommentCountByVideo::getVideoId,
                        CommentRepository.CommentCountByVideo::getCommentCount));
    }

    @Transactional(readOnly = true)
    public SubscriptionStateResponse getSubscriptionState(String slug, Optional<UUID> viewerId) {
        ChannelEntity channel = loadChannel(slug);
        boolean subscribed = viewerId
                .map(id -> subscriptionRepository.existsBySubscriberIdAndChannelId(id, channel.getId()))
                .orElse(false);
        return new SubscriptionStateResponse(subscribed, subscriptionRepository.countByChannelId(channel.getId()));
    }

    @Transactional
    public ChannelResponse updateOwnedChannel(UUID userId, UpdateChannelRequest request) {
        ChannelEntity channel = channelRepository.findByUserId(userId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        String title = request.title().trim();
        if (title.isEmpty()) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Укажите название канала");
        }
        channel.setTitle(title);
        if (request.description() != null) {
            String desc = request.description().trim();
            channel.setDescription(desc.isEmpty() ? null : desc);
        }
        channelRepository.save(channel);
        return toChannelResponse(channel, Optional.of(userId));
    }

    @Transactional
    public SubscriptionStateResponse toggleSubscription(UUID userId, String slug) {
        ChannelEntity channel = loadChannel(slug);
        if (channel.getUserId().equals(userId)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя подписаться на свой канал");
        }
        boolean exists = subscriptionRepository.existsBySubscriberIdAndChannelId(userId, channel.getId());
        if (exists) {
            subscriptionRepository.deleteBySubscriberIdAndChannelId(userId, channel.getId());
        } else {
            SubscriptionEntity sub = new SubscriptionEntity();
            sub.setSubscriberId(userId);
            sub.setChannelId(channel.getId());
            subscriptionRepository.save(sub);
        }
        boolean subscribed = subscriptionRepository.existsBySubscriberIdAndChannelId(userId, channel.getId());
        return new SubscriptionStateResponse(subscribed, subscriptionRepository.countByChannelId(channel.getId()));
    }

    private ChannelEntity loadChannel(String slug) {
        return channelRepository.findBySlug(slug)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
    }

    private ChannelResponse toChannelResponse(ChannelEntity channel, Optional<UUID> viewerId) {
        UserEntity ownerUser = userRepository.findById(channel.getUserId()).orElse(null);
        String ownerName = ownerUser != null
                ? (ownerUser.getDisplayName() != null ? ownerUser.getDisplayName() : ownerUser.getEmail())
                : null;
        boolean isOwner = viewerId.map(channel.getUserId()::equals).orElse(false);
        boolean subscribed = viewerId
                .map(id -> subscriptionRepository.existsBySubscriberIdAndChannelId(id, channel.getId()))
                .orElse(false);
        return new ChannelResponse(
                channel.getId(),
                channel.getTitle(),
                channel.getSlug(),
                channel.getDescription(),
                ownerName,
                subscriptionRepository.countByChannelId(channel.getId()),
                subscribed,
                isOwner
        );
    }
}