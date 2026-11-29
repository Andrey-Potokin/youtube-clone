package com.youtubeclone.service;

import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.domain.video.VideoAclEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.repository.VideoAclRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.web.dto.VideoAccessEntryResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class VideoAccessGrantService {

    private final VideoRepository videoRepository;
    private final VideoAclRepository videoAclRepository;
    private final UserRepository userRepository;
    private final VideoAccessService videoAccessService;

    public VideoAccessGrantService(
            VideoRepository videoRepository,
            VideoAclRepository videoAclRepository,
            UserRepository userRepository,
            VideoAccessService videoAccessService
    ) {
        this.videoRepository = videoRepository;
        this.videoAclRepository = videoAclRepository;
        this.userRepository = userRepository;
        this.videoAccessService = videoAccessService;
    }

    @Transactional(readOnly = true)
    public List<VideoAccessEntryResponse> listGrants(UUID ownerId, UUID videoId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireOwner(video, ownerId);
        requirePrivate(video);
        List<VideoAclEntity> rows = videoAclRepository.findByVideoIdOrderByCreatedAtAsc(videoId);
        List<VideoAccessEntryResponse> out = new ArrayList<>(rows.size());
        for (VideoAclEntity row : rows) {
            UserEntity user = userRepository.findById(row.getUserId())
                    .orElse(null);
            if (user == null) {
                continue;
            }
            out.add(new VideoAccessEntryResponse(
                    user.getId(),
                    user.getEmail(),
                    user.getDisplayName(),
                    row.getCreatedAt()
            ));
        }
        return out;
    }

    @Transactional
    public VideoAccessEntryResponse grantByEmail(UUID ownerId, UUID videoId, String rawEmail) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireOwner(video, ownerId);
        requirePrivate(video);

        String email = rawEmail.trim();
        UserEntity target = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Пользователь с таким email не найден"));
        if (videoAccessService.isOwner(video, target.getId())) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Владелец канала уже имеет доступ");
        }
        if (videoAclRepository.existsByVideoIdAndUserId(videoId, target.getId())) {
            throw new ServiceException(HttpStatus.CONFLICT, "Доступ уже выдан");
        }

        VideoAclEntity acl = new VideoAclEntity();
        acl.setVideoId(videoId);
        acl.setUserId(target.getId());
        acl.setGrantedBy(ownerId);
        videoAclRepository.save(acl);

        return new VideoAccessEntryResponse(
                target.getId(),
                target.getEmail(),
                target.getDisplayName(),
                acl.getCreatedAt()
        );
    }

    @Transactional
    public void revoke(UUID ownerId, UUID videoId, UUID targetUserId) {
        VideoEntity video = loadVideo(videoId);
        videoAccessService.requireOwner(video, ownerId);
        requirePrivate(video);
        if (videoAccessService.isOwner(video, targetUserId)) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя отозвать доступ у владельца");
        }
        if (!videoAclRepository.existsByVideoIdAndUserId(videoId, targetUserId)) {
            throw new ServiceException(HttpStatus.NOT_FOUND, "Пользователь не в списке доступа");
        }
        videoAclRepository.deleteByVideoIdAndUserId(videoId, targetUserId);
    }

    private static void requirePrivate(VideoEntity video) {
        if (!"PRIVATE".equals(video.getVisibility())) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Доступ по списку настраивается только для приватных видео");
        }
    }

    private VideoEntity loadVideo(UUID videoId) {
        return videoRepository.findActiveById(videoId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Видео не найдено"));
    }
}