package com.youtubeclone.service;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.VideoAclRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class VideoAccessService {

    private final ChannelRepository channelRepository;
    private final VideoAclRepository videoAclRepository;

    public VideoAccessService(ChannelRepository channelRepository, VideoAclRepository videoAclRepository) {
        this.channelRepository = channelRepository;
        this.videoAclRepository = videoAclRepository;
    }

    public boolean canView(VideoEntity video, Optional<UUID> viewerId) {
        if (video.getDeletedAt() != null) {
            return false;
        }
        if ("HIDDEN".equals(video.getStatus())) {
            return viewerId.map(id -> isOwner(video, id)).orElse(false);
        }
        String status = video.getStatus();
        if (!"READY".equals(status)
                && !"PROCESSING".equals(status)
                && !"PENDING_MODERATION".equals(status)
                && !"REJECTED".equals(status)) {
            return viewerId.map(id -> isOwner(video, id)).orElse(false);
        }
        return switch (video.getVisibility()) {
            case "PUBLIC" -> true;
            case "UNLISTED" -> true;
            case "PRIVATE" -> viewerId.map(id -> canViewPrivate(video, id)).orElse(false);
            default -> false;
        };
    }

    public void requireView(VideoEntity video, Optional<UUID> viewerId) {
        if (!canView(video, viewerId)) {
            throw new ServiceException(HttpStatus.FORBIDDEN, "Нет доступа к видео");
        }
    }

    public boolean isOwner(VideoEntity video, UUID userId) {
        return channelRepository.findById(video.getChannelId())
                .map(ChannelEntity::getUserId)
                .filter(userId::equals)
                .isPresent();
    }

    public void requireOwner(VideoEntity video, UUID userId) {
        if (!isOwner(video, userId)) {
            throw new ServiceException(HttpStatus.FORBIDDEN, "Доступно только владельцу канала");
        }
    }

    private boolean canViewPrivate(VideoEntity video, UUID userId) {
        if (isOwner(video, userId)) {
            return true;
        }
        return videoAclRepository.existsByVideoIdAndUserId(video.getId(), userId);
    }
}