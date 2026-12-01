package com.youtubeclone.service;

import com.youtubeclone.domain.comment.CommentEntity;
import com.youtubeclone.domain.comment.CommentReactionEntity;
import com.youtubeclone.domain.report.CommentReportEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.domain.video.VideoDislikeEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.domain.video.VideoLikeEntity;
import com.youtubeclone.repository.CommentReactionRepository;
import com.youtubeclone.repository.CommentReportRepository;
import com.youtubeclone.repository.CommentRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.repository.VideoDislikeRepository;
import com.youtubeclone.repository.VideoLikeRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.CommentReactionStateResponse;
import com.youtubeclone.web.dto.CommentReportCreatedResponse;
import com.youtubeclone.web.dto.CommentResponse;
import com.youtubeclone.web.dto.CreateCommentRequest;
import com.youtubeclone.web.dto.CreateReportRequest;
import com.youtubeclone.web.dto.LikeStateResponse;
import com.youtubeclone.web.dto.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class VideoEngagementService {

    private static final String REACTION_LIKE = "LIKE";
    private static final String REACTION_DISLIKE = "DISLIKE";
    private static final String REPORT_OPEN = "OPEN";

    private final VideoRepository videoRepository;
    private final VideoLikeRepository videoLikeRepository;
    private final VideoDislikeRepository videoDislikeRepository;
    private final CommentRepository commentRepository;
    private final CommentReactionRepository commentReactionRepository;
    private final CommentReportRepository commentReportRepository;
    private final UserRepository userRepository;
    private final VideoAccessService videoAccessService;

    public VideoEngagementService(
            VideoRepository videoRepository,
            VideoLikeRepository videoLikeRepository,
            VideoDislikeRepository videoDislikeRepository,
            CommentRepository commentRepository,
            CommentReactionRepository commentReactionRepository,
            CommentReportRepository commentReportRepository,
            UserRepository userRepository,
            VideoAccessService videoAccessService
    ) {
        this.videoRepository = videoRepository;
        this.videoLikeRepository = videoLikeRepository;
        this.videoDislikeRepository = videoDislikeRepository;
        this.commentRepository = commentRepository;
        this.commentReactionRepository = commentReactionRepository;
        this.commentReportRepository = commentReportRepository;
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
        boolean disliked = viewerId
                .map(id -> videoDislikeRepository.existsByUserIdAndVideoId(id, videoId))
                .orElse(false);
        return new LikeStateResponse(liked, disliked, video.getLikeCount());
    }

    @Transactional
    public LikeStateResponse toggleLike(UUID userId, UUID videoId) {
        VideoEntity video = loadViewableVideo(videoId, Optional.of(userId));
        requireReadyForEngagement(video);
        if (videoDislikeRepository.existsByUserIdAndVideoId(userId, videoId)) {
            videoDislikeRepository.deleteByUserIdAndVideoId(userId, videoId);
        }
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
        return getLikeState(videoId, Optional.of(userId));
    }

    @Transactional
    public LikeStateResponse toggleDislike(UUID userId, UUID videoId) {
        VideoEntity video = loadViewableVideo(videoId, Optional.of(userId));
        requireReadyForEngagement(video);
        if (videoLikeRepository.existsByUserIdAndVideoId(userId, videoId)) {
            videoLikeRepository.deleteByUserIdAndVideoId(userId, videoId);
            videoRepository.decrementLikeCount(videoId);
        }
        boolean exists = videoDislikeRepository.existsByUserIdAndVideoId(userId, videoId);
        if (exists) {
            videoDislikeRepository.deleteByUserIdAndVideoId(userId, videoId);
        } else {
            VideoDislikeEntity dislike = new VideoDislikeEntity();
            dislike.setUserId(userId);
            dislike.setVideoId(videoId);
            videoDislikeRepository.save(dislike);
        }
        return getLikeState(videoId, Optional.of(userId));
    }

    @Transactional(readOnly = true)
    public PagedResponse<CommentResponse> listComments(
            UUID videoId,
            int page,
            int size,
            String sort,
            UUID parentId,
            Optional<UUID> viewerId
    ) {
        VideoEntity video = loadViewableVideo(videoId, viewerId);
        requireReadyForEngagement(video);
        int safeSize = Math.min(Math.max(size, 1), 100);

        if (parentId != null) {
            CommentEntity parent = commentRepository.findById(parentId)
                    .filter(c -> c.getVideoId().equals(videoId) && !c.isHidden())
                    .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Комментарий не найден"));
            if (parent.getParentId() != null) {
                throw new ServiceException(HttpStatus.BAD_REQUEST, "Ответы доступны только для корневых комментариев");
            }
            List<CommentEntity> replies = commentRepository.findByParentIdAndHiddenFalseOrderByCreatedAtAsc(parentId);
            return mapCommentsPage(replies, page, safeSize, viewerId, Map.of());
        }

        Page<CommentEntity> comments = listRootComments(videoId, sort, page, safeSize);
        Map<UUID, Long> replyCounts = loadReplyCounts(comments.getContent());
        var items = mapCommentEntities(comments.getContent(), viewerId, replyCounts);
        return new PagedResponse<>(items, page, safeSize, comments.getTotalElements(), comments.getTotalPages());
    }

    @Transactional(readOnly = true)
    public long countComments(UUID videoId, Optional<UUID> viewerId) {
        VideoEntity video = loadViewableVideo(videoId, viewerId);
        requireReadyForEngagement(video);
        return commentRepository.countByVideoIdAndHiddenFalse(videoId);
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
        comment.setLikeCount(0);
        commentRepository.save(comment);
        return toCommentResponse(comment, Map.of(author.getId(), author), Optional.empty(), 0L);
    }

    @Transactional
    public CommentReactionStateResponse toggleCommentLike(UUID userId, UUID videoId, UUID commentId) {
        CommentEntity comment = loadCommentForReaction(userId, videoId, commentId);
        return toggleCommentReaction(userId, comment, REACTION_LIKE);
    }

    @Transactional
    public CommentReactionStateResponse toggleCommentDislike(UUID userId, UUID videoId, UUID commentId) {
        CommentEntity comment = loadCommentForReaction(userId, videoId, commentId);
        return toggleCommentReaction(userId, comment, REACTION_DISLIKE);
    }

    @Transactional
    public CommentReportCreatedResponse createCommentReport(UUID reporterId, UUID videoId, UUID commentId, CreateReportRequest request) {
        VideoEntity video = loadViewableVideo(videoId, Optional.of(reporterId));
        requireReadyForEngagement(video);
        CommentEntity comment = commentRepository.findById(commentId)
                .filter(c -> c.getVideoId().equals(videoId) && !c.isHidden())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Комментарий не найден"));
        if (comment.getUserId().equals(reporterId)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя пожаловаться на свой комментарий");
        }
        if (commentReportRepository.existsByCommentIdAndReporterIdAndStatus(commentId, reporterId, REPORT_OPEN)) {
            throw new ServiceException(HttpStatus.CONFLICT, "Активная жалоба уже отправлена");
        }

        CommentReportEntity report = new CommentReportEntity();
        report.setCommentId(commentId);
        report.setVideoId(videoId);
        report.setReporterId(reporterId);
        report.setReason(request.reason().trim());
        report.setStatus(REPORT_OPEN);
        commentReportRepository.save(report);

        return new CommentReportCreatedResponse(
                report.getId(),
                commentId,
                videoId,
                report.getStatus(),
                report.getCreatedAt()
        );
    }

    private CommentReactionStateResponse toggleCommentReaction(UUID userId, CommentEntity comment, String targetReaction) {
        var existing = commentReactionRepository.findByUserIdAndCommentId(userId, comment.getId());
        if (existing.isPresent()) {
            CommentReactionEntity reaction = existing.get();
            if (targetReaction.equals(reaction.getReaction())) {
                commentReactionRepository.deleteByUserIdAndCommentId(userId, comment.getId());
                if (REACTION_LIKE.equals(targetReaction)) {
                    commentRepository.decrementLikeCount(comment.getId());
                }
            } else {
                if (REACTION_LIKE.equals(reaction.getReaction())) {
                    commentRepository.decrementLikeCount(comment.getId());
                }
                reaction.setReaction(targetReaction);
                commentReactionRepository.save(reaction);
                if (REACTION_LIKE.equals(targetReaction)) {
                    commentRepository.incrementLikeCount(comment.getId());
                }
            }
        } else {
            CommentReactionEntity reaction = new CommentReactionEntity();
            reaction.setUserId(userId);
            reaction.setCommentId(comment.getId());
            reaction.setReaction(targetReaction);
            commentReactionRepository.save(reaction);
            if (REACTION_LIKE.equals(targetReaction)) {
                commentRepository.incrementLikeCount(comment.getId());
            }
        }
        return readCommentReactionState(userId, comment.getId());
    }

    private CommentReactionStateResponse readCommentReactionState(UUID userId, UUID commentId) {
        CommentEntity refreshed = commentRepository.findById(commentId).orElseThrow();
        var reaction = commentReactionRepository.findByUserIdAndCommentId(userId, commentId);
        boolean liked = reaction.map(r -> REACTION_LIKE.equals(r.getReaction())).orElse(false);
        boolean disliked = reaction.map(r -> REACTION_DISLIKE.equals(r.getReaction())).orElse(false);
        return new CommentReactionStateResponse(liked, disliked, refreshed.getLikeCount());
    }

    private CommentEntity loadCommentForReaction(UUID userId, UUID videoId, UUID commentId) {
        loadViewableVideo(videoId, Optional.of(userId));
        return commentRepository.findById(commentId)
                .filter(c -> c.getVideoId().equals(videoId) && !c.isHidden())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Комментарий не найден"));
    }

    private Page<CommentEntity> listRootComments(UUID videoId, String sort, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size);
        if (sort != null && sort.equalsIgnoreCase("newest")) {
            return commentRepository.findByVideoIdAndParentIdIsNullAndHiddenFalseOrderByCreatedAtDesc(videoId, pageable);
        }
        return commentRepository.findByVideoIdAndParentIdIsNullAndHiddenFalseOrderByLikeCountDescCreatedAtDesc(
                videoId,
                pageable
        );
    }

    private Map<UUID, Long> loadReplyCounts(List<CommentEntity> roots) {
        if (roots.isEmpty()) {
            return Map.of();
        }
        Set<UUID> parentIds = roots.stream().map(CommentEntity::getId).collect(Collectors.toSet());
        return commentRepository.countRepliesByParentIds(parentIds).stream()
                .collect(Collectors.toMap(
                        CommentRepository.ReplyCountByParent::getParentId,
                        CommentRepository.ReplyCountByParent::getReplyCount
                ));
    }

    private PagedResponse<CommentResponse> mapCommentsPage(
            List<CommentEntity> all,
            int page,
            int size,
            Optional<UUID> viewerId,
            Map<UUID, Long> replyCounts
    ) {
        int from = Math.min(page * size, all.size());
        int to = Math.min(from + size, all.size());
        List<CommentEntity> slice = from >= all.size() ? List.of() : all.subList(from, to);
        var items = mapCommentEntities(slice, viewerId, replyCounts);
        int totalPages = all.isEmpty() ? 0 : (int) Math.ceil((double) all.size() / size);
        return new PagedResponse<>(items, page, size, all.size(), totalPages);
    }

    private List<CommentResponse> mapCommentEntities(
            List<CommentEntity> comments,
            Optional<UUID> viewerId,
            Map<UUID, Long> replyCounts
    ) {
        if (comments.isEmpty()) {
            return List.of();
        }
        Set<UUID> authorIds = comments.stream().map(CommentEntity::getUserId).collect(Collectors.toSet());
        Map<UUID, UserEntity> users = userRepository.findAllById(authorIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        Map<UUID, CommentReactionEntity> reactions = loadViewerReactions(viewerId, comments);
        return comments.stream()
                .map(c -> {
                    long replies = replyCounts.getOrDefault(c.getId(), 0L);
                    if (c.getParentId() != null) {
                        replies = 0;
                    }
                    return toCommentResponse(c, users, Optional.ofNullable(reactions.get(c.getId())), replies);
                })
                .toList();
    }

    private Map<UUID, CommentReactionEntity> loadViewerReactions(Optional<UUID> viewerId, List<CommentEntity> comments) {
        if (viewerId.isEmpty()) {
            return Map.of();
        }
        Set<UUID> ids = comments.stream().map(CommentEntity::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return commentReactionRepository.findByUserIdAndCommentIdIn(viewerId.get(), ids).stream()
                .collect(Collectors.toMap(CommentReactionEntity::getCommentId, Function.identity()));
    }

    private CommentResponse toCommentResponse(
            CommentEntity comment,
            Map<UUID, UserEntity> users,
            Optional<CommentReactionEntity> reaction,
            long replyCount
    ) {
        UserEntity author = users.get(comment.getUserId());
        String authorName = author != null
                ? (author.getDisplayName() != null ? author.getDisplayName() : author.getEmail())
                : "Пользователь";
        boolean liked = reaction.map(r -> REACTION_LIKE.equals(r.getReaction())).orElse(false);
        boolean disliked = reaction.map(r -> REACTION_DISLIKE.equals(r.getReaction())).orElse(false);
        return new CommentResponse(
                comment.getId(),
                comment.getVideoId(),
                comment.getUserId(),
                authorName,
                comment.getParentId(),
                comment.getBody(),
                comment.getCreatedAt(),
                comment.getLikeCount(),
                liked,
                disliked,
                replyCount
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