package com.youtubeclone.service;

import com.youtubeclone.domain.comment.CommentEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.domain.video.VideoLikeEntity;
import com.youtubeclone.repository.CommentRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.repository.VideoLikeRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.CommentResponse;
import com.youtubeclone.web.dto.CreateCommentRequest;
import com.youtubeclone.web.dto.LikeStateResponse;
import com.youtubeclone.web.dto.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class VideoEngagementService {

    private final VideoRepository videoRepository;
    private final VideoLikeRepository videoLikeRepository;
    private final CommentRepository commentRepository;
    private final UserRepository userRepository;
    private final VideoAccessService videoAccessService;

    public VideoEngagementService(
            VideoRepository videoRepository,
            VideoLikeRepository videoLikeRepository,
            CommentRepository commentRepository,
            UserRepository userRepository,
            VideoAccessService videoAccessService
    ) {
        this.videoRepository = videoRepository;
        this.videoLikeRepository = videoLikeRepository;
        this.commentRepository = commentRepository;
        this.userRepository = userRepository;
        this.videoAccessService = videoAccessService;
    }

    @Transactional(readOnly = true)
    public LikeStateResponse getLikeState(UUID videoId, Optional<UUID> viewerId) {
        VideoEntity video = loadViewableVideo(videoId, viewerId);
        requireReadyForEngagement(video);
        boolean liked = viewerId
                .map(id -> videoLikeRepository.existsByUserIdAndVideoId(id, videoId))
                .orElse(false);
        return new LikeStateResponse(liked, video.getLikeCount());
    }

    @Transactional
    public LikeStateResponse toggleLike(UUID userId, UUID videoId) {
        VideoEntity video = loadViewableVideo(videoId, Optional.of(userId));
        requireReadyForEngagement(video);
        boolean exists = videoLikeRepository.existsByUserIdAndVideoId(userId, videoId);
        if (exists) {
            videoLikeRepository.deleteByUserIdAndVideoId(userId, videoId);
            videoRepository.decrementLikeCount(videoId);
        } else {
            VideoLikeEntity like = new VideoLikeEntity();
            like.setUserId(userId);
            like.setVideoId(videoId);
            videoLikeRepository.save(like);
            videoRepository.incrementLikeCount(videoId);
        }
        VideoEntity updated = videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
        boolean liked = videoLikeRepository.existsByUserIdAndVideoId(userId, videoId);
        return new LikeStateResponse(liked, updated.getLikeCount());
    }

    @Transactional(readOnly = true)
    public PagedResponse<CommentResponse> listComments(UUID videoId, int page, int size, Optional<UUID> viewerId) {
        VideoEntity video = loadViewableVideo(videoId, viewerId);
        requireReadyForEngagement(video);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<CommentEntity> comments = commentRepository.findByVideoIdAndHiddenFalseOrderByCreatedAtAsc(
                videoId,
                PageRequest.of(page, safeSize)
        );
        Set<UUID> authorIds = comments.getContent().stream()
                .map(CommentEntity::getUserId)
                .collect(Collectors.toSet());
        Map<UUID, UserEntity> users = userRepository.findAllById(authorIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        var items = comments.getContent().stream()
                .map(c -> toCommentResponse(c, users))
                .toList();
        return new PagedResponse<>(items, page, safeSize, comments.getTotalElements(), comments.getTotalPages());
    }

    @Transactional
    public CommentResponse addComment(UUID userId, UUID videoId, CreateCommentRequest request) {
        VideoEntity video = loadViewableVideo(videoId, Optional.of(userId));
        requireReadyForEngagement(video);
        if (request.parentId() != null) {
            CommentEntity parent = commentRepository.findById(request.parentId())
                    .filter(p -> p.getVideoId().equals(videoId) && !p.isHidden())
                    .orElseThrow(() -> new ServiceException(HttpStatus.BAD_REQUEST, "Родительский комментарий не найден"));
            if (parent.getParentId() != null) {
                throw new ServiceException(HttpStatus.BAD_REQUEST, "Ответ только на корневой комментарий");
            }
        }
        UserEntity author = userRepository.findById(userId)
                .orElseThrow(() -> new ServiceException(HttpStatus.UNAUTHORIZED, "Пользователь не найден"));

        CommentEntity comment = new CommentEntity();
        comment.setVideoId(videoId);
        comment.setUserId(userId);
        comment.setParentId(request.parentId());
        comment.setBody(request.body().trim());
        commentRepository.save(comment);
        return toCommentResponse(comment, Map.of(author.getId(), author));
    }

    private CommentResponse toCommentResponse(CommentEntity comment, Map<UUID, UserEntity> users) {
        UserEntity author = users.get(comment.getUserId());
        String authorName = author != null
                ? (author.getDisplayName() != null ? author.getDisplayName() : author.getEmail())
                : "Пользователь";
        return new CommentResponse(
                comment.getId(),
                comment.getVideoId(),
                comment.getUserId(),
                authorName,
                comment.getParentId(),
                comment.getBody(),
                comment.getCreatedAt()
        );
    }

    private VideoEntity loadViewableVideo(UUID videoId, Optional<UUID> viewerId) {
        VideoEntity video = videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
        videoAccessService.requireView(video, viewerId);
        return video;
    }

    private static void requireReadyForEngagement(VideoEntity video) {
        if (!"READY".equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Лайки и комментарии доступны после обработки");
        }
    }
}