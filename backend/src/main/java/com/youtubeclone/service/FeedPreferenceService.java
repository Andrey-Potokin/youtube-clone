package com.youtubeclone.service;

import com.youtubeclone.domain.feed.UserBlockedChannelEntity;
import com.youtubeclone.domain.feed.UserHiddenVideoEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.UserBlockedChannelRepository;
import com.youtubeclone.repository.UserHiddenVideoRepository;
import com.youtubeclone.repository.VideoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class FeedPreferenceService {

    private final VideoRepository videoRepository;
    private final ChannelRepository channelRepository;
    private final UserHiddenVideoRepository hiddenVideoRepository;
    private final UserBlockedChannelRepository blockedChannelRepository;
    private final VideoAccessService videoAccessService;

    public FeedPreferenceService(
            VideoRepository videoRepository,
            ChannelRepository channelRepository,
            UserHiddenVideoRepository hiddenVideoRepository,
            UserBlockedChannelRepository blockedChannelRepository,
            VideoAccessService videoAccessService
    ) {
        this.videoRepository = videoRepository;
        this.channelRepository = channelRepository;
        this.hiddenVideoRepository = hiddenVideoRepository;
        this.blockedChannelRepository = blockedChannelRepository;
        this.videoAccessService = videoAccessService;
    }

    @Transactional
    public void hideVideo(UUID userId, UUID videoId) {
        VideoEntity video = loadVisibleVideo(videoId, userId);
        if (videoAccessService.isOwner(video, userId)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя скрыть своё видео");
        }
        if (hiddenVideoRepository.existsByUserIdAndVideoId(userId, videoId)) {
            return;
        }
        UserHiddenVideoEntity row = new UserHiddenVideoEntity();
        row.setUserId(userId);
        row.setVideoId(videoId);
        hiddenVideoRepository.save(row);
    }

    @Transactional
    public void unhideVideo(UUID userId, UUID videoId) {
        hiddenVideoRepository.deleteByUserIdAndVideoId(userId, videoId);
    }

    @Transactional
    public void blockChannelForUser(UUID userId, UUID videoId) {
        VideoEntity video = loadVisibleVideo(videoId, userId);
        if (videoAccessService.isOwner(video, userId)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя скрыть свой канал");
        }
        UUID channelId = video.getChannelId();
        if (!blockedChannelRepository.existsByUserIdAndChannelId(userId, channelId)) {
            UserBlockedChannelEntity row = new UserBlockedChannelEntity();
            row.setUserId(userId);
            row.setChannelId(channelId);
            blockedChannelRepository.save(row);
        }
        hideVideo(userId, videoId);
    }

    @Transactional
    public void unblockChannel(UUID userId, String channelSlug) {
        var channel = channelRepository.findBySlug(channelSlug)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        blockedChannelRepository.deleteByUserIdAndChannelId(userId, channel.getId());
    }

    public boolean isVideoHiddenForUser(UUID userId, UUID videoId) {
        return hiddenVideoRepository.existsByUserIdAndVideoId(userId, videoId);
    }

    public boolean isChannelBlockedForUser(UUID userId, UUID channelId) {
        return blockedChannelRepository.existsByUserIdAndChannelId(userId, channelId);
    }

    private VideoEntity loadVisibleVideo(UUID videoId, UUID userId) {
        VideoEntity video = videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
        videoAccessService.requireView(video, Optional.of(userId));
        return video;
    }
}