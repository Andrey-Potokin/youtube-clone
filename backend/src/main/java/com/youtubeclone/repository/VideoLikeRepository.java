package com.youtubeclone.repository;

import com.youtubeclone.domain.video.VideoLikeEntity;
import com.youtubeclone.domain.video.VideoLikeId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VideoLikeRepository extends JpaRepository<VideoLikeEntity, VideoLikeId> {

    boolean existsByUserIdAndVideoId(UUID userId, UUID videoId);

    void deleteByUserIdAndVideoId(UUID userId, UUID videoId);

    Page<VideoLikeEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}