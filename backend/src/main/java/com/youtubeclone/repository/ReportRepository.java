package com.youtubeclone.repository;

import com.youtubeclone.domain.report.ReportEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<ReportEntity, UUID> {

    boolean existsByVideoIdAndReporterIdAndStatus(UUID videoId, UUID reporterId, String status);

    Page<ReportEntity> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Optional<ReportEntity> findByIdAndStatus(UUID id, String status);
}