package com.youtubeclone.repository;

import com.youtubeclone.domain.video.VideoAclId;
import com.youtubeclone.domain.video.VideoAclEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VideoAclRepository extends JpaRepository<VideoAclEntity, VideoAclId> {

    boolean existsByVideoIdAndUserId(UUID videoId, UUID userId);

    List<VideoAclEntity> findByVideoIdOrderByCreatedAtAsc(UUID videoId);

    void deleteByVideoIdAndUserId(UUID videoId, UUID userId);
}