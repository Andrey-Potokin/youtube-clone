package com.youtubeclone.service;

import com.youtubeclone.config.AppProperties;
import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.video.MediaJobEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.MediaJobRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.storage.ObjectStorageService;
import com.youtubeclone.web.dto.InitiateUploadRequest;
import com.youtubeclone.web.dto.InitiateUploadResponse;
import com.youtubeclone.web.dto.ThumbnailUploadRequest;
import com.youtubeclone.web.dto.ThumbnailUploadResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.PlaybackResponse;
import com.youtubeclone.web.dto.VideoCardResponse;
import com.youtubeclone.web.dto.VideoDetailResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class VideoService {

    private static final String MP4 = "video/mp4";
    private static final String STATUS_PENDING_MODERATION = "PENDING_MODERATION";

    private final VideoRepository videoRepository;
    private final ChannelRepository channelRepository;
    private final MediaJobRepository mediaJobRepository;
    private final ObjectStorageService objectStorageService;
    private final VideoAccessService videoAccessService;
    private final long uploadPresignMinutes;
    private final long playbackPresignMinutes;
    private final boolean videoPreModerationEnabled;

    public VideoService(
            VideoRepository videoRepository,
            ChannelRepository channelRepository,
            MediaJobRepository mediaJobRepository,
            ObjectStorageService objectStorageService,
            VideoAccessService videoAccessService,
            AppProperties properties
    ) {
        this.videoRepository = videoRepository;
        this.channelRepository = channelRepository;
        this.mediaJobRepository = mediaJobRepository;
        this.objectStorageService = objectStorageService;
        this.videoAccessService = videoAccessService;
        this.uploadPresignMinutes = properties.minio().presignUploadMinutes();
        this.playbackPresignMinutes = properties.minio().presignPlaybackMinutes();
        this.videoPreModerationEnabled = properties.moderation().videoPreModerationEnabled();
    }

    @Transactional
    public InitiateUploadResponse initiateUpload(UUID userId, InitiateUploadRequest request) {
        if (!MP4.equalsIgnoreCase(request.contentType())) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Разрешён только video/mp4");
        }
        ChannelEntity channel = channelRepository.findByUserId(userId)
                .orElseThrow(() -> new ServiceException(HttpStatus.BAD_REQUEST, "Сначала создайте канал (регистрация создаёт канал автоматически)"));

        VideoEntity video = new VideoEntity();
        video.setChannelId(channel.getId());
        video.setTitle(request.title().trim());
        video.setDescription(request.description());
        video.setVisibility(request.visibility() != null ? request.visibility() : "PUBLIC");
        video.setStatus("UPLOADING");
        video.setContentType(request.contentType());
        video.setSizeBytes(request.sizeBytes());
        videoRepository.save(video);

        String objectKey = ObjectStorageService.videoObjectKey(video.getId());
        video.setObjectKey(objectKey);
        videoRepository.save(video);

        String uploadUrl = objectStorageService.presignedPutUrl(objectKey, request.contentType());
        return new InitiateUploadResponse(video.getId(), uploadUrl, objectKey, uploadPresignMinutes);
    }

    @Transactional
    public ThumbnailUploadResponse initiateThumbnailUpload(UUID userId, UUID videoId, ThumbnailUploadRequest request) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireOwner(video, userId);
        if (!"UPLOADING".equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Превью можно загрузить только до завершения загрузки видео");
        }
        String thumbnailKey = ObjectStorageService.thumbnailObjectKey(videoId);
        String uploadUrl = objectStorageService.presignedPutUrl(thumbnailKey, request.contentType());
        return new ThumbnailUploadResponse(videoId, uploadUrl, thumbnailKey, uploadPresignMinutes);
    }

    @Transactional
    public VideoDetailResponse completeThumbnailUpload(UUID userId, UUID videoId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireOwner(video, userId);
        if (!"UPLOADING".equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Превью можно подтвердить только до завершения загрузки видео");
        }
        String thumbnailKey = ObjectStorageService.thumbnailObjectKey(videoId);
        try {
            objectStorageService.headObject(thumbnailKey);
        } catch (Exception e) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Файл превью ещё не загружен в хранилище");
        }
        video.setThumbnailKey(thumbnailKey);
        videoRepository.save(video);
        ChannelEntity channel = channelRepository.findById(video.getChannelId()).orElseThrow();
        return toDetail(video, channel, Optional.of(userId));
    }

    @Transactional
    public VideoDetailResponse completeUpload(UUID userId, UUID videoId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireOwner(video, userId);
        if (!"UPLOADING".equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Загрузка уже завершена или недоступна");
        }
        String objectKey = video.getObjectKey();
        if (objectKey == null || objectKey.isBlank()) {
            throw new ServiceException(HttpStatus.INTERNAL_SERVER_ERROR, "Не задан object_key");
        }

        HeadObjectResponse head;
        try {
            head = objectStorageService.headObject(objectKey);
        } catch (Exception e) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Файл ещё не загружен в хранилище");
        }
        if (head.contentLength() != null) {
            video.setSizeBytes(head.contentLength());
        }

        video.setStatus("PROCESSING");
        videoRepository.save(video);

        MediaJobEntity job = new MediaJobEntity();
        job.setVideoId(video.getId());
        job.setStatus("PENDING");
        mediaJobRepository.save(job);

        ChannelEntity channel = channelRepository.findById(video.getChannelId()).orElseThrow();
        return toDetail(video, channel, Optional.of(userId));
    }

    @Transactional(readOnly = true)
    public PagedResponse<VideoCardResponse> searchPublic(String query, int page, int size, Optional<UUID> viewerId) {
        String q = query != null ? query.trim() : "";
        if (q.length() < 2) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Запрос — минимум 2 символа");
        }
        int safeSize = Math.min(Math.max(size, 1), 50);
        UUID feedUserId = viewerId.orElse(null);
        try {
            Page<VideoEntity> videos = videoRepository.searchPublic(
                    q,
                    feedUserId,
                    PageRequest.of(page, safeSize)
            );
            var items = videos.getContent().stream().map(this::toCard).toList();
            return new PagedResponse<>(items, page, safeSize, videos.getTotalElements(), videos.getTotalPages());
        } catch (Exception e) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Некорректный поисковый запрос");
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<VideoCardResponse> listPublicFeed(int page, int size, Optional<UUID> viewerId) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<VideoEntity> videos = videoRepository.findPublicFeed(
                viewerId.orElse(null),
                PageRequest.of(page, safeSize)
        );
        var items = videos.getContent().stream()
                .map(this::toCard)
                .toList();
        return new PagedResponse<>(items, page, safeSize, videos.getTotalElements(), videos.getTotalPages());
    }

    @Transactional(readOnly = true)
    public VideoDetailResponse getVideo(UUID videoId, Optional<UUID> viewerId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireView(video, viewerId);
        ChannelEntity channel = channelRepository.findById(video.getChannelId())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Канал не найден"));
        return toDetail(video, channel, viewerId);
    }

    @Transactional(readOnly = true)
    public PlaybackResponse getPlayback(UUID videoId, Optional<UUID> viewerId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireView(video, viewerId);
        if (!"READY".equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Видео ещё обрабатывается");
        }

        String playbackUrl = objectStorageService.presignedGetUrl(video.getObjectKey());
        String thumbnailUrl = video.getThumbnailKey() != null
                ? objectStorageService.presignedGetUrl(video.getThumbnailKey())
                : null;
        return new PlaybackResponse(videoId, playbackUrl, thumbnailUrl, playbackPresignMinutes);
    }

    @Transactional(readOnly = true)
    public PlaybackResponse getModerationPlayback(UUID videoId) {
        VideoEntity video = loadVideo(videoId);
        if (!STATUS_PENDING_MODERATION.equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Видео не в очереди модерации");
        }
        if (video.getObjectKey() == null || video.getObjectKey().isBlank()) {
            throw new ServiceException(HttpStatus.CONFLICT, "Файл видео не найден");
        }
        String playbackUrl = objectStorageService.presignedGetUrl(video.getObjectKey());
        String thumbnailUrl = video.getThumbnailKey() != null
                ? objectStorageService.presignedGetUrl(video.getThumbnailKey())
                : null;
        return new PlaybackResponse(videoId, playbackUrl, thumbnailUrl, playbackPresignMinutes);
    }

    @Transactional
    public void recordView(UUID videoId, Optional<UUID> viewerId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireView(video, viewerId);
        if (!"READY".equals(video.getStatus())) {
            return;
        }
        videoRepository.incrementViewCount(videoId);
    }

    private VideoEntity loadVideo(UUID videoId) {
        return videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
    }

    public VideoCardResponse toCard(VideoEntity video) {
        ChannelEntity channel = channelRepository.findById(video.getChannelId()).orElse(null);
        String thumbnailUrl = video.getThumbnailKey() != null
                ? objectStorageService.presignedGetUrl(video.getThumbnailKey())
                : null;
        return new VideoCardResponse(
                video.getId(),
                video.getTitle(),
                video.getDescription(),
                channel != null ? channel.getTitle() : null,
                channel != null ? channel.getSlug() : null,
                thumbnailUrl,
                video.getViewCount(),
                video.getLikeCount(),
                video.getPublishedAt(),
                video.getStatus(),
                video.getVisibility(),
                null,
                0L
        );
    }

    public VideoCardResponse toCard(VideoEntity video, String moderationNote, long commentCount) {
        ChannelEntity channel = channelRepository.findById(video.getChannelId()).orElse(null);
        String thumbnailUrl = video.getThumbnailKey() != null
                ? objectStorageService.presignedGetUrl(video.getThumbnailKey())
                : null;
        return new VideoCardResponse(
                video.getId(),
                video.getTitle(),
                video.getDescription(),
                channel != null ? channel.getTitle() : null,
                channel != null ? channel.getSlug() : null,
                thumbnailUrl,
                video.getViewCount(),
                video.getLikeCount(),
                video.getPublishedAt(),
                video.getStatus(),
                video.getVisibility(),
                moderationNote,
                commentCount
        );
    }

    private VideoDetailResponse toDetail(VideoEntity video, ChannelEntity channel, Optional<UUID> viewerId) {
        String thumbnailUrl = video.getThumbnailKey() != null
                ? objectStorageService.presignedGetUrl(video.getThumbnailKey())
                : null;
        boolean owner = viewerId.map(id -> videoAccessService.isOwner(video, id)).orElse(false);
        String moderationNote = null;
        if (owner && "REJECTED".equals(video.getStatus())) {
            String note = video.getModerationNote();
            if (note != null && !note.isBlank()) {
                moderationNote = note.trim();
            }
        }
        return new VideoDetailResponse(
                video.getId(),
                video.getTitle(),
                video.getDescription(),
                video.getVisibility(),
                video.getStatus(),
                channel.getTitle(),
                channel.getSlug(),
                channel.getId(),
                thumbnailUrl,
                video.getViewCount(),
                video.getLikeCount(),
                video.getPublishedAt(),
                owner,
                moderationNote
        );
    }

    @Transactional
    public void markReadyFromWorker(UUID videoId, String thumbnailKey) {
        VideoEntity video = loadVideo(videoId);
        if (thumbnailKey != null && !thumbnailKey.isBlank()) {
            video.setThumbnailKey(thumbnailKey);
        }
        if (videoPreModerationEnabled) {
            video.setStatus(STATUS_PENDING_MODERATION);
        } else {
            publishVideoReady(video);
        }
        videoRepository.save(video);
    }

    @Transactional
    public void approveVideo(UUID videoId) {
        VideoEntity video = loadVideo(videoId);
        if (!STATUS_PENDING_MODERATION.equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Видео не ожидает модерации");
        }
        publishVideoReady(video);
        videoRepository.save(video);
    }

    private static void publishVideoReady(VideoEntity video) {
        video.setStatus("READY");
        video.setModerationNote(null);
        if (video.getPublishedAt() == null) {
            video.setPublishedAt(Instant.now());
        }
    }

    @Transactional
    public void rejectVideo(UUID videoId, String moderationNote) {
        VideoEntity video = loadVideo(videoId);
        if (!STATUS_PENDING_MODERATION.equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Видео не ожидает модерации");
        }
        video.setStatus("REJECTED");
        video.setModerationNote(moderationNote);
        videoRepository.save(video);
    }

    @Transactional
    public void markFailedFromWorker(UUID videoId, String error) {
        VideoEntity video = loadVideo(videoId);
        video.setStatus("FAILED");
        videoRepository.save(video);
    }
}