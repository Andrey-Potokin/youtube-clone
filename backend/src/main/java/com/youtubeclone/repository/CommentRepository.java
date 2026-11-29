package com.youtubeclone.repository;

import com.youtubeclone.domain.comment.CommentEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CommentRepository extends JpaRepository<CommentEntity, UUID> {

    Page<CommentEntity> findByVideoIdAndHiddenFalseOrderByCreatedAtAsc(UUID videoId, Pageable pageable);
}