package com.youtubeclone.repository;

import com.youtubeclone.domain.video.VideoDislikeEntity;
import com.youtubeclone.domain.video.VideoDislikeId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VideoDislikeRepository extends JpaRepository<VideoDislikeEntity, VideoDislikeId> {

    boolean existsByUserIdAndVideoId(UUID userId, UUID videoId);

    void deleteByUserIdAndVideoId(UUID userId, UUID videoId);
}