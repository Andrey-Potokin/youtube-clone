package com.youtubeclone.repository;

import com.youtubeclone.domain.comment.CommentEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CommentRepository extends JpaRepository<CommentEntity, UUID> {

    Page<CommentEntity> findByVideoIdAndParentIdIsNullAndHiddenFalseOrderByCreatedAtDesc(
            UUID videoId,
            Pageable pageable
    );

    Page<CommentEntity> findByVideoIdAndParentIdIsNullAndHiddenFalseOrderByLikeCountDescCreatedAtDesc(
            UUID videoId,
            Pageable pageable
    );

    List<CommentEntity> findByParentIdAndHiddenFalseOrderByCreatedAtAsc(UUID parentId);

    long countByParentIdAndHiddenFalse(UUID parentId);

    long countByVideoIdAndHiddenFalse(UUID videoId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CommentEntity c SET c.likeCount = c.likeCount + 1 WHERE c.id = :id")
    int incrementLikeCount(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE CommentEntity c
            SET c.likeCount = CASE WHEN c.likeCount > 0 THEN c.likeCount - 1 ELSE 0 END
            WHERE c.id = :id
            """)
    int decrementLikeCount(@Param("id") UUID id);

    interface CommentCountByVideo {
        UUID getVideoId();

        long getCommentCount();
    }

    interface ReplyCountByParent {
        UUID getParentId();

        long getReplyCount();
    }

    @Query("""
            SELECT c.videoId AS videoId, COUNT(c) AS commentCount
            FROM CommentEntity c
            WHERE c.videoId IN :videoIds AND c.hidden = false
            GROUP BY c.videoId
            """)
    List<CommentCountByVideo> countVisibleByVideoIds(@Param("videoIds") Collection<UUID> videoIds);

    @Query("""
            SELECT c.parentId AS parentId, COUNT(c) AS replyCount
            FROM CommentEntity c
            WHERE c.parentId IN :parentIds AND c.hidden = false
            GROUP BY c.parentId
            """)
    List<ReplyCountByParent> countRepliesByParentIds(@Param("parentIds") Collection<UUID> parentIds);
}