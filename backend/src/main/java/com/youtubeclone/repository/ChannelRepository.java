package com.youtubeclone.repository;

import com.youtubeclone.domain.channel.ChannelEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ChannelRepository extends JpaRepository<ChannelEntity, UUID> {

    Optional<ChannelEntity> findByUserId(UUID userId);

    boolean existsBySlug(String slug);
}