package com.youtubeclone.repository;

import com.youtubeclone.domain.feed.UserHiddenVideoEntity;
import com.youtubeclone.domain.feed.UserHiddenVideoId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserHiddenVideoRepository extends JpaRepository<UserHiddenVideoEntity, UserHiddenVideoId> {

    boolean existsByUserIdAndVideoId(UUID userId, UUID videoId);

    void deleteByUserIdAndVideoId(UUID userId, UUID videoId);
}