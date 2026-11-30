package com.youtubeclone.service;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.comment.CommentEntity;
import com.youtubeclone.domain.report.ReportEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.CommentRepository;
import com.youtubeclone.repository.ReportRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.storage.ObjectStorageService;
import com.youtubeclone.web.dto.CreateReportRequest;
import com.youtubeclone.web.dto.ModerateVideoRequest;
import com.youtubeclone.web.dto.ModerationReportResponse;
import com.youtubeclone.web.dto.ModerationVideoResponse;
import com.youtubeclone.web.dto.PagedResponse;
import com.youtubeclone.web.dto.ReportCreatedResponse;
import com.youtubeclone.web.dto.ResolveReportRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ModerationService {

    private static final String STATUS_OPEN = "OPEN";
    private static final String STATUS_RESOLVED = "RESOLVED";
    private static final String STATUS_DISMISSED = "DISMISSED";

    private final ReportRepository reportRepository;
    private final VideoRepository videoRepository;
    private final VideoAccessService videoAccessService;
    private final UserRepository userRepository;
    private final ChannelRepository channelRepository;
    private final CommentRepository commentRepository;
    private final VideoService videoService;
    private final ObjectStorageService objectStorageService;

    public ModerationService(
            ReportRepository reportRepository,
            VideoRepository videoRepository,
            VideoAccessService videoAccessService,
            UserRepository userRepository,
            ChannelRepository channelRepository,
            CommentRepository commentRepository,
            VideoService videoService,
            ObjectStorageService objectStorageService
    ) {
        this.reportRepository = reportRepository;
        this.videoRepository = videoRepository;
        this.videoAccessService = videoAccessService;
        this.userRepository = userRepository;
        this.channelRepository = channelRepository;
        this.commentRepository = commentRepository;
        this.videoService = videoService;
        this.objectStorageService = objectStorageService;
    }

    @Transactional
    public ReportCreatedResponse createReport(UUID reporterId, UUID videoId, CreateReportRequest request) {
        VideoEntity video = videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
        videoAccessService.requireView(video, Optional.of(reporterId));
        if (!"READY".equals(video.getStatus())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Жалобу можно подать только на готовое видео");
        }
        if (videoAccessService.isOwner(video, reporterId)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя пожаловаться на своё видео");
        }
        if (reportRepository.existsByVideoIdAndReporterIdAndStatus(videoId, reporterId, STATUS_OPEN)) {
            throw new ServiceException(HttpStatus.CONFLICT, "Активная жалоба уже отправлена");
        }

        ReportEntity report = new ReportEntity();
        report.setVideoId(videoId);
        report.setReporterId(reporterId);
        report.setReason(request.reason().trim());
        report.setStatus(STATUS_OPEN);
        reportRepository.save(report);

        return new ReportCreatedResponse(report.getId(), videoId, report.getStatus(), report.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public PagedResponse<ModerationReportResponse> listReports(String status, int page, int size) {
        String filter = status != null && !status.isBlank() ? status.trim().toUpperCase() : STATUS_OPEN;
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<ReportEntity> reports = reportRepository.findByStatusOrderByCreatedAtDesc(
                filter,
                PageRequest.of(page, safeSize)
        );
        if (reports.isEmpty()) {
            return new PagedResponse<>(java.util.List.of(), page, safeSize, 0, 0);
        }

        Set<UUID> videoIds = reports.getContent().stream().map(ReportEntity::getVideoId).collect(Collectors.toSet());
        Set<UUID> reporterIds = reports.getContent().stream().map(ReportEntity::getReporterId).collect(Collectors.toSet());

        Map<UUID, VideoEntity> videos = videoRepository.findAllById(videoIds).stream()
                .collect(Collectors.toMap(VideoEntity::getId, Function.identity()));
        Map<UUID, UserEntity> reporters = userRepository.findAllById(reporterIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));

        Set<UUID> channelIds = videos.values().stream().map(VideoEntity::getChannelId).collect(Collectors.toSet());
        Map<UUID, ChannelEntity> channels = channelRepository.findAllById(channelIds).stream()
                .collect(Collectors.toMap(ChannelEntity::getId, Function.identity()));

        var items = reports.getContent().stream()
                .map(r -> toModerationReport(r, videos, channels, reporters))
                .toList();

        return new PagedResponse<>(items, page, safeSize, reports.getTotalElements(), reports.getTotalPages());
    }

    @Transactional
    public void resolveReport(UUID moderatorId, UUID reportId, ResolveReportRequest request) {
        ReportEntity report = reportRepository.findByIdAndStatus(reportId, STATUS_OPEN)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Жалоба не найдена или уже закрыта"));

        VideoEntity video = videoRepository.findActiveById(report.getVideoId())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));

        Instant now = Instant.now();
        report.setResolvedBy(moderatorId);
        report.setResolvedAt(now);
        if (request.resolutionNote() != null && !request.resolutionNote().isBlank()) {
            report.setResolutionNote(request.resolutionNote().trim());
        }

        switch (request.action()) {
            case "HIDE_VIDEO" -> {
                video.setStatus("HIDDEN");
                videoRepository.save(video);
                report.setStatus(STATUS_RESOLVED);
            }
            case "DISMISS" -> report.setStatus(STATUS_DISMISSED);
            default -> throw new ServiceException(HttpStatus.BAD_REQUEST, "Неизвестное действие");
        }
        reportRepository.save(report);
    }

    @Transactional
    public void setCommentHidden(UUID moderatorId, UUID commentId, boolean hidden) {
        CommentEntity comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Комментарий не найден"));
        comment.setHidden(hidden);
        commentRepository.save(comment);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ModerationVideoResponse> listPendingVideos(int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<VideoEntity> videos = videoRepository.findModerationQueue(
                "PENDING_MODERATION",
                PageRequest.of(page, safeSize)
        );
        if (videos.isEmpty()) {
            return new PagedResponse<>(java.util.List.of(), page, safeSize, 0, 0);
        }
        Set<UUID> channelIds = videos.getContent().stream().map(VideoEntity::getChannelId).collect(Collectors.toSet());
        Map<UUID, ChannelEntity> channels = channelRepository.findAllById(channelIds).stream()
                .collect(Collectors.toMap(ChannelEntity::getId, Function.identity()));
        var items = videos.getContent().stream()
                .map(v -> toModerationVideo(v, channels))
                .toList();
        return new PagedResponse<>(items, page, safeSize, videos.getTotalElements(), videos.getTotalPages());
    }

    @Transactional
    public void moderateVideo(UUID moderatorId, UUID videoId, ModerateVideoRequest request) {
        VideoEntity video = videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
        switch (request.action()) {
            case "APPROVE" -> videoService.approveVideo(videoId);
            case "REJECT" -> {
                if (request.resolutionNote() == null || request.resolutionNote().isBlank()) {
                    throw new ServiceException(HttpStatus.BAD_REQUEST, "Укажите сообщение при отклонении");
                }
                videoService.rejectVideo(videoId, request.resolutionNote().trim());
            }
            default -> throw new ServiceException(HttpStatus.BAD_REQUEST, "Неизвестное действие");
        }
    }

    private static ModerationReportResponse toModerationReport(
            ReportEntity report,
            Map<UUID, VideoEntity> videos,
            Map<UUID, ChannelEntity> channels,
            Map<UUID, UserEntity> reporters
    ) {
        VideoEntity video = videos.get(report.getVideoId());
        String videoTitle = video != null ? video.getTitle() : "—";
        String channelTitle = null;
        if (video != null) {
            ChannelEntity channel = channels.get(video.getChannelId());
            channelTitle = channel != null ? channel.getTitle() : null;
        }
        UserEntity reporter = reporters.get(report.getReporterId());
        String reporterName = reporter != null
                ? (reporter.getDisplayName() != null ? reporter.getDisplayName() : reporter.getEmail())
                : "—";
        return new ModerationReportResponse(
                report.getId(),
                report.getVideoId(),
                videoTitle,
                channelTitle,
                report.getReporterId(),
                reporterName,
                report.getReason(),
                report.getStatus(),
                report.getCreatedAt()
        );
    }

    private ModerationVideoResponse toModerationVideo(VideoEntity video, Map<UUID, ChannelEntity> channels) {
        ChannelEntity channel = channels.get(video.getChannelId());
        String thumbnailUrl = video.getThumbnailKey() != null
                ? objectStorageService.presignedGetUrl(video.getThumbnailKey())
                : null;
        return new ModerationVideoResponse(
                video.getId(),
                video.getTitle(),
                channel != null ? channel.getTitle() : null,
                channel != null ? channel.getSlug() : null,
                thumbnailUrl,
                video.getVisibility(),
                video.getCreatedAt()
        );
    }
}