package com.youtubeclone.repository;

import com.youtubeclone.domain.video.MediaJobEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface MediaJobRepository extends JpaRepository<MediaJobEntity, UUID> {
}