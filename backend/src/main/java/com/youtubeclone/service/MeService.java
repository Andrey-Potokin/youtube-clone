package com.youtubeclone.service;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.ChannelResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.VideoCardResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class MeService {

    private final ChannelRepository channelRepository;
    private final VideoRepository videoRepository;
    private final VideoService videoService;
    private final ChannelService channelService;

    public MeService(
            ChannelRepository channelRepository,
            VideoRepository videoRepository,
            VideoService videoService,
            ChannelService channelService
    ) {
        this.channelRepository = channelRepository;
        this.videoRepository = videoRepository;
        this.videoService = videoService;
        this.channelService = channelService;
    }

    @Transactional(readOnly = true)
    public ChannelResponse myChannel(UUID userId) {
        ChannelEntity channel = channelRepository.findByUserId(userId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        return channelService.getChannel(channel.getSlug(), java.util.Optional.of(userId));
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