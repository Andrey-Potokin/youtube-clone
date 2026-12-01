package com.youtubeclone.repository;

import com.youtubeclone.domain.report.CommentReportEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CommentReportRepository extends JpaRepository<CommentReportEntity, UUID> {

    boolean existsByCommentIdAndReporterIdAndStatus(UUID commentId, UUID reporterId, String status);

    Page<CommentReportEntity> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Optional<CommentReportEntity> findByIdAndStatus(UUID id, String status);
}