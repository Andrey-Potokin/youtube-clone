package com.youtubeclone.repository;

import com.youtubeclone.domain.feed.UserBlockedChannelEntity;
import com.youtubeclone.domain.feed.UserBlockedChannelId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserBlockedChannelRepository extends JpaRepository<UserBlockedChannelEntity, UserBlockedChannelId> {

    boolean existsByUserIdAndChannelId(UUID userId, UUID channelId);

    void deleteByUserIdAndChannelId(UUID userId, UUID channelId);
}