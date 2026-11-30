package com.youtubeclone.service;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.playlist.PlaylistEntity;
import com.youtubeclone.domain.playlist.PlaylistItemEntity;
import com.youtubeclone.domain.playlist.PlaylistItemId;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.CommentRepository;
import com.youtubeclone.repository.PlaylistItemRepository;
import com.youtubeclone.repository.PlaylistRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.AddPlaylistItemRequest;
import com.youtubeclone.web.dto.CreatePlaylistRequest;
import com.youtubeclone.web.dto.PlaylistDetailResponse;
import com.youtubeclone.web.dto.PlaylistSummaryResponse;
import com.youtubeclone.web.dto.VideoCardResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PlaylistService {

    private final PlaylistRepository playlistRepository;
    private final PlaylistItemRepository playlistItemRepository;
    private final ChannelRepository channelRepository;
    private final VideoRepository videoRepository;
    private final CommentRepository commentRepository;
    private final VideoService videoService;
    private final VideoAccessService videoAccessService;

    public PlaylistService(
            PlaylistRepository playlistRepository,
            PlaylistItemRepository playlistItemRepository,
            ChannelRepository channelRepository,
            VideoRepository videoRepository,
            CommentRepository commentRepository,
            VideoService videoService,
            VideoAccessService videoAccessService
    ) {
        this.playlistRepository = playlistRepository;
        this.playlistItemRepository = playlistItemRepository;
        this.channelRepository = channelRepository;
        this.videoRepository = videoRepository;
        this.commentRepository = commentRepository;
        this.videoService = videoService;
        this.videoAccessService = videoAccessService;
    }

    @Transactional(readOnly = true)
    public List<PlaylistSummaryResponse> listChannelPlaylists(String slug, Optional<UUID> viewerId) {
        ChannelEntity channel = loadChannel(slug);
        boolean owner = viewerId.map(channel.getUserId()::equals).orElse(false);
        List<PlaylistEntity> playlists = playlistRepository.findVisibleForChannel(channel.getId(), owner);
        return playlists.stream()
                .map(p -> new PlaylistSummaryResponse(
                        p.getId(),
                        p.getTitle(),
                        p.getVisibility(),
                        playlistItemRepository.countByIdPlaylistId(p.getId())
                ))
                .toList();
    }

    @Transactional
    public PlaylistSummaryResponse createPlaylist(UUID userId, String slug, CreatePlaylistRequest request) {
        ChannelEntity channel = loadChannel(slug);
        if (!channel.getUserId().equals(userId)) {
            throw new ServiceException(HttpStatus.FORBIDDEN, "Плейлист может создать только владелец канала");
        }
        PlaylistEntity playlist = new PlaylistEntity();
        playlist.setChannelId(channel.getId());
        playlist.setTitle(request.title().trim());
        String visibility = request.visibilityOrDefault();
        if (!List.of("PUBLIC", "PRIVATE", "UNLISTED").contains(visibility)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Недопустимая видимость плейлиста");
        }
        playlist.setVisibility(visibility);
        playlistRepository.save(playlist);
        return new PlaylistSummaryResponse(playlist.getId(), playlist.getTitle(), playlist.getVisibility(), 0);
    }

    @Transactional(readOnly = true)
    public PlaylistDetailResponse getPlaylist(UUID playlistId, Optional<UUID> viewerId) {
        PlaylistEntity playlist = playlistRepository.findById(playlistId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Плейлист не найден"));
        ChannelEntity channel = channelRepository.findById(playlist.getChannelId())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        boolean owner = viewerId.map(channel.getUserId()::equals).orElse(false);
        if (!canViewPlaylist(playlist, owner)) {
            throw new ServiceException(HttpStatus.FORBIDDEN, "Нет доступа к плейлисту");
        }

        List<PlaylistItemEntity> items = playlistItemRepository.findByPlaylistIdOrderByPosition(playlistId);
        List<VideoEntity> visibleVideos = new ArrayList<>();
        for (PlaylistItemEntity item : items) {
            UUID videoId = item.getId().getVideoId();
            videoRepository.findActiveById(videoId).ifPresent(video -> {
                if (videoAccessService.canView(video, viewerId)) {
                    visibleVideos.add(video);
                }
            });
        }
        Map<UUID, Long> commentCounts = commentCountsByVideoIds(visibleVideos);
        List<VideoCardResponse> cards = visibleVideos.stream()
                .map(v -> videoService.toCard(
                        v,
                        owner ? v.getModerationNote() : null,
                        commentCounts.getOrDefault(v.getId(), 0L)))
                .toList();

        return new PlaylistDetailResponse(
                playlist.getId(),
                playlist.getTitle(),
                playlist.getVisibility(),
                channel.getTitle(),
                channel.getSlug(),
                owner,
                cards
        );
    }

    @Transactional
    public void addVideo(UUID userId, UUID playlistId, AddPlaylistItemRequest request) {
        PlaylistEntity playlist = loadOwnedPlaylist(playlistId, userId);
        VideoEntity video = videoRepository.findActiveById(request.videoId())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
        if (!video.getChannelId().equals(playlist.getChannelId())) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "В плейлист канала можно добавить только свои видео");
        }
        String status = video.getStatus();
        boolean allowed = "READY".equals(status)
                || "PROCESSING".equals(status)
                || "PENDING_MODERATION".equals(status);
        if (!allowed) {
            throw new ServiceException(HttpStatus.CONFLICT, "Видео нельзя добавить в плейлист в текущем статусе");
        }
        if (playlistItemRepository.existsByIdPlaylistIdAndIdVideoId(playlistId, video.getId())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Видео уже в плейлисте");
        }
        int nextPos = playlistItemRepository.findMaxPosition(playlistId) + 1;
        PlaylistItemEntity item = new PlaylistItemEntity();
        item.setId(new PlaylistItemId(playlistId, video.getId()));
        item.setPosition(nextPos);
        playlistItemRepository.save(item);
    }

    @Transactional
    public void removeVideo(UUID userId, UUID playlistId, UUID videoId) {
        loadOwnedPlaylist(playlistId, userId);
        PlaylistItemEntity item = playlistItemRepository.findByIdPlaylistIdAndIdVideoId(playlistId, videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не в плейлисте"));
        playlistItemRepository.delete(item);
    }

    @Transactional
    public void deletePlaylist(UUID userId, UUID playlistId) {
        PlaylistEntity playlist = loadOwnedPlaylist(playlistId, userId);
        playlistItemRepository.findByPlaylistIdOrderByPosition(playlistId)
                .forEach(playlistItemRepository::delete);
        playlistRepository.delete(playlist);
    }

    private PlaylistEntity loadOwnedPlaylist(UUID playlistId, UUID userId) {
        PlaylistEntity playlist = playlistRepository.findById(playlistId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Плейлист не найден"));
        ChannelEntity channel = channelRepository.findById(playlist.getChannelId())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        if (!channel.getUserId().equals(userId)) {
            throw new ServiceException(HttpStatus.FORBIDDEN, "Доступно только владельцу канала");
        }
        return playlist;
    }

    private ChannelEntity loadChannel(String slug) {
        return channelRepository.findBySlug(slug)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
    }

    private static boolean canViewPlaylist(PlaylistEntity playlist, boolean owner) {
        if (owner) {
            return true;
        }
        return "PUBLIC".equals(playlist.getVisibility()) || "UNLISTED".equals(playlist.getVisibility());
    }

    private Map<UUID, Long> commentCountsByVideoIds(List<VideoEntity> videos) {
        if (videos.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = videos.stream().map(VideoEntity::getId).toList();
        return commentRepository.countVisibleByVideoIds(ids).stream()
                .collect(Collectors.toMap(
                        CommentRepository.CommentCountByVideo::getVideoId,
                        CommentRepository.CommentCountByVideo::getCommentCount));
    }
}