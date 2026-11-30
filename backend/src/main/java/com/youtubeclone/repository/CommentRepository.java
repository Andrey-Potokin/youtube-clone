package com.youtubeclone.repository;

import com.youtubeclone.domain.comment.CommentEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CommentRepository extends JpaRepository<CommentEntity, UUID> {

    Page<CommentEntity> findByVideoIdAndHiddenFalseOrderByCreatedAtAsc(UUID videoId, Pageable pageable);

    long countByVideoIdAndHiddenFalse(UUID videoId);

    interface CommentCountByVideo {
        UUID getVideoId();

        long getCommentCount();
    }

    @Query("""
            SELECT c.videoId AS videoId, COUNT(c) AS commentCount
            FROM CommentEntity c
            WHERE c.videoId IN :videoIds AND c.hidden = false
            GROUP BY c.videoId
            """)
    List<CommentCountByVideo> countVisibleByVideoIds(@Param("videoIds") Collection<UUID> videoIds);
}